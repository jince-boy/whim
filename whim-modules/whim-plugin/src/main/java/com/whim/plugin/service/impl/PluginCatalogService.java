package com.whim.plugin.service.impl;

import com.whim.core.exception.ServiceException;
import com.whim.core.utils.RestClientUtils;
import com.whim.plugin.config.PluginRuntimeProperties;
import com.whim.plugin.model.vo.PluginMarketVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 从宿主指定的 GitHub 仓库核验官方包，插件和浏览器均不能指定信任来源。
 */
@Slf4j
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
    private Map<String, String> digests = Map.of();
    private long refreshedAt;
    private long validityNanos;

    /**
     * 显式刷新市场时同步替换完整的摘要索引，不复用前端提交的下载地址或来源标记。
     *
     * @return 通过校验的仓库清单
     */
    public synchronized PluginMarketVO refreshCatalog() {
        try {
            PluginMarketVO market = getRepositoryCatalog();
            Map<String, String> current = new LinkedHashMap<>();
            for (PluginMarketVO.Item item : market.getPlugins()) {
                current.put(item.getPluginId() + "@" + item.getVersion(), item.getSha256());
            }
            digests = Map.copyOf(current);
            validityNanos = Duration.ofMinutes(5).toNanos();
            return market;
        } catch (ServiceException exception) {
            // 网络和清单异常不能沿用上次的官方判定，短暂缓存失败以免每行重复访问仓库。
            digests = Map.of();
            validityNanos = Duration.ofSeconds(15).toNanos();
            throw exception;
        } finally {
            refreshedAt = System.nanoTime();
        }
    }

    /**
     * 读取本次批量判断使用的只读清单。无法核实时仍可走第三方风险确认流程。
     *
     * @return 按插件标识和版本索引的官方摘要
     */
    public synchronized Map<String, String> getOfficialDigests() {
        if (System.nanoTime() - refreshedAt >= validityNanos || validityNanos == 0) {
            try {
                refreshCatalog();
            } catch (ServiceException exception) {
                log.warn("无法核验官方插件清单，按第三方插件处理，原因={}", exception.getMessage());
            }
        }
        return digests;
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
            if (versions.putIfAbsent(pluginId + "@" + version, item) != null) {
                throw new ServiceException("插件市场清单包含重复的插件版本");
            }
        }
        return new PluginMarketVO(repositoryUrl, true, List.copyOf(versions.values()));
    }
}
