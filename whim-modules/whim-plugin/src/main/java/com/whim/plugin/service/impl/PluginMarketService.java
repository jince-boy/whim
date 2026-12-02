package com.whim.plugin.service.impl;

import com.whim.core.exception.ServiceException;
import com.whim.core.utils.RestClientUtils;
import com.whim.plugin.config.PluginRuntimeProperties;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.vo.PluginMarketVO;
import com.whim.plugin.service.IInstalledPluginService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 读取配置的 GitHub 市场清单并匹配本地安装版本。
 */
@Service
@RequiredArgsConstructor
public class PluginMarketService {
    private static final Pattern REPOSITORY = Pattern.compile(
            "https://github\\.com/([A-Za-z0-9-]+)/([A-Za-z0-9_-][A-Za-z0-9._-]*?)(?:\\.git)?/?");
    private static final int MAX_CATALOG_BYTES = 1024 * 1024;
    private final PluginRuntimeProperties properties;
    private final IInstalledPluginService installations;
    private final JsonMapper mapper;

    /**
     * 读取默认分支的市场清单，并标记当前部署已经安装的插件版本。
     *
     * @return 市场来源、清单发布状态及插件版本列表
     */
    public PluginMarketVO getPluginMarket() {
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
            catalog = RestClientUtils.getRestClient().get().uri(downloadBase + "catalog.json")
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
        // 根据插件标识批量查询，翻页和已安装但停用的版本均不会影响市场状态。
        if (!versions.isEmpty()) {
            List<String> pluginIds = versions.values().stream().map(PluginMarketVO.Item::getPluginId).distinct().toList();
            List<InstalledPlugin> local = installations.lambdaQuery()
                    .select(InstalledPlugin::getPluginId, InstalledPlugin::getVersion)
                    .in(InstalledPlugin::getPluginId, pluginIds).list();
            for (InstalledPlugin installation : local) {
                PluginMarketVO.Item item = versions.get(installation.getPluginId() + "@" + installation.getVersion());
                if (item != null) {
                    item.setInstalled(true);
                }
            }
        }
        return new PluginMarketVO(repositoryUrl, true, List.copyOf(versions.values()));
    }
}
