package com.whim.plugin.service.impl;

import com.whim.core.exception.ServiceException;
import com.whim.core.utils.RestClientUtils;
import com.whim.plugin.config.PluginRuntimeProperties;
import com.whim.plugin.model.dto.MarketInstallDTO;
import com.whim.plugin.model.vo.PluginMarketVO;
import com.whim.plugin.support.PluginPackageReader;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 从宿主指定的 GitHub 仓库核验官方包，插件和浏览器均不能指定信任来源。
 */
@lombok.extern.slf4j.Slf4j
@Service
@RequiredArgsConstructor
public class PluginCatalogService {
    private static final Pattern REPOSITORY = Pattern.compile(
            "https://github\\.com/([A-Za-z0-9-]+)/([A-Za-z0-9_-][A-Za-z0-9._-]*?)(?:\\.git)?/?");
    private static final int MAX_CATALOG_BYTES = 1024 * 1024;
    private final PluginRuntimeProperties properties;
    private final JsonMapper mapper;
    private final RestClient client = RestClientUtils.createRestClient(HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).followRedirects(HttpClient.Redirect.NEVER).build(), Duration.ofSeconds(4));
    private final Set<String> reservedIds = ConcurrentHashMap.newKeySet();
    private volatile Map<String, String> logos = Map.of();
    private final RestClient downloads = RestClientUtils.createRestClient(HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build(), Duration.ofSeconds(60));

    /**
     * 读取宿主指定的官方仓库。来源一经安装即固定，不再随清单变化。
     *
     * @return 校验后的清单
     */
    public PluginMarketVO refreshCatalog() {
        PluginMarketVO market = getRepositoryCatalog();
        Map<String, String> images = new LinkedHashMap<>();
        for (PluginMarketVO.Item item : market.getPlugins()) {
            reservedIds.add(item.getPluginId());
            if (item.getLogo() != null) {
                images.put(item.getSha256().toLowerCase(Locale.ROOT), item.getLogo());
            }
        }
        logos = Map.copyOf(images);
        return market;
    }

    /**
     * 本地安装不依赖网络。保留历史官方标识及官方命名空间。
     *
     * @param pluginId 包内标识
     * @return 是否为市场专用标识
     */
    public boolean isReserved(String pluginId) {
        return "appPackage".equals(pluginId) || pluginId.startsWith("whim") || reservedIds.contains(pluginId);
    }

    /**
     * 仅下载后端重新核验的清单文件，不接受客户端地址或跳转。
     *
     * @param selection 用户选择的精确版本
     * @param archive 本次安装独占的临时文件
     */
    public void downloadMarketPackage(MarketInstallDTO selection, Path archive) {
        PluginMarketVO.Item item = refreshCatalog().getPlugins().stream()
                .filter(entry -> entry.getPluginId().equals(selection.getPluginId())
                        && entry.getVersion().equals(selection.getVersion())
                        && entry.getSha256().equalsIgnoreCase(selection.getSha256()))
                .findFirst().orElseThrow(() -> new ServiceException("市场版本或摘要已变更，请刷新后重新选择"));
        try {
            downloads.get().uri(item.getDownloadUrl()).exchange((request, response) -> {
                if (response.getStatusCode().value() != 200) {
                    throw new ServiceException("官方插件包下载失败，请稍后重试");
                }
                // 不依赖 Content-Length，分块响应也限制写入长度。
                try (InputStream input = response.getBody(); OutputStream output = Files.newOutputStream(archive)) {
                    byte[] buffer = new byte[16384];
                    int count;
                    long total = 0;
                    while ((count = input.read(buffer)) != -1) {
                        total += count;
                        if (total > PluginPackageReader.MAX_PACKAGE_SIZE) {
                            throw new IllegalArgumentException("官方插件包超过 64 MiB");
                        }
                        output.write(buffer, 0, count);
                    }
                }
                return null;
            });
        } catch (RestClientException exception) {
            throw new ServiceException("下载官方插件包失败", exception);
        }
    }

    /**
     * 为未携带图片的旧官方包查找本次市场核验缓存的图片，不单独发起网络请求。
     *
     * @param sha256 宿主计算并核验通过的归档摘要
     * @return 官方仓库图片地址，未发布图片时为空
     */
    public synchronized String getOfficialLogo(String sha256) {
        return logos.get(sha256);
    }

    /**
     * 从配置的公开仓库读取并校验版本元数据，不向仓库传送本地插件信息。
     *
     * @return 仓库地址和经校验的版本列表
     */
    private PluginMarketVO getRepositoryCatalog() {
        String configured = properties.getMarketRepository();
        Matcher repository = REPOSITORY.matcher(configured == null ? "" : configured.strip());
        if (!repository.matches()) {
            throw new ServiceException("插件市场仓库须配置为公开 GitHub 仓库的 HTTPS 地址");
        }
        String repositoryPath = repository.group(1) + "/" + repository.group(2);
        String repositoryUrl = "https://github.com/" + repositoryPath;
        String downloadBase = "https://raw.githubusercontent.com/" + repositoryPath + "/HEAD/";
        byte[] catalog;
        try {
            catalog = client.get().uri(downloadBase + "catalog.json")
                    .exchange((request, response) -> {
                        if (response.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                            return null;
                        }
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            throw new ServiceException("GitHub 返回异常，无法读取插件市场清单");
                        }
                        return response.getBody().readNBytes(MAX_CATALOG_BYTES + 1);
                    });
        } catch (RestClientException exception) {
            throw new ServiceException("连接插件市场失败，请稍后重试", exception);
        }
        if (catalog == null) {
            return new PluginMarketVO(repositoryUrl, false, List.of());
        }
        if (catalog.length > MAX_CATALOG_BYTES) {
            throw new ServiceException("插件市场清单超过 1 MiB");
        }
        JsonNode entries;
        try {
            entries = mapper.readTree(catalog);
        } catch (JacksonException exception) {
            throw new ServiceException("插件市场清单不是有效的 JSON", exception);
        }
        if (entries == null || !entries.isArray()) {
            throw new ServiceException("插件市场清单必须是插件版本数组");
        }
        Map<String, PluginMarketVO.Item> versions = new LinkedHashMap<>();
        for (JsonNode entry : entries) {
            String pluginId = entry.path("pluginId").asString("");
            String version = entry.path("version").asString("");
            String file = entry.path("file").asString("");
            String digest = entry.path("sha256").asString("");
            String name = entry.path("name").asString("");
            // 下载目标始终限于配置仓库根目录，每个版本必须绑定唯一的软件包摘要。
            if (!pluginId.matches("[a-z][A-Za-z0-9]{0,63}") || version.isBlank() || version.length() > 128
                    || name.isBlank() || !file.matches("[A-Za-z0-9_-][A-Za-z0-9._-]*\\.zip")
                    || !digest.matches("[0-9a-fA-F]{64}")) {
                throw new ServiceException("插件市场清单中的版本信息、文件名或 SHA-256 无效");
            }
            PluginMarketVO.Item item = new PluginMarketVO.Item(pluginId, name, version,
                    entry.path("description").asString(""), downloadBase + file, digest);
            // 市场预览仅使用同一公开仓库内的图片，不能通过清单指定任意主机或跨目录访问。
            String logo = entry.path("logo").asString("");
            if (logo.length() <= 180 && logo.matches("(?:[a-zA-Z0-9_-]+/)*[a-zA-Z0-9_-][a-zA-Z0-9._-]*[.]png")) {
                item.setLogo(downloadBase + logo);
            }
            try {
                item.setIcon(PluginPackageReader.getPluginIcon(entry));
            } catch (IllegalArgumentException exception) {
                // 展示字段异常不能使整份官方摘要索引失效。
                log.warn("忽略插件市场中无效的图标，插件={}", pluginId);
            }
            if (versions.putIfAbsent(pluginId + "@" + version, item) != null) {
                throw new ServiceException("插件市场清单包含重复的插件版本");
            }
        }
        return new PluginMarketVO(repositoryUrl, true, List.copyOf(versions.values()));
    }
}
