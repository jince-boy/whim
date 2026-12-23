package com.whim.plugin.service.impl;

import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.vo.PluginMarketVO;
import com.whim.plugin.service.IInstalledPluginService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 对照官方 GitHub 市场清单与当前安装包的实际内容。
 */
@Service
@RequiredArgsConstructor
public class PluginMarketService {
    private final PluginCatalogService catalog;
    private final IInstalledPluginService installations;

    /**
     * 刷新市场清单，只有内容相同的安装包才标记为已安装。
     *
     * @return 市场来源、清单发布状态及版本列表
     */
    public PluginMarketVO getPluginMarket() {
        PluginMarketVO market = catalog.refreshCatalog();
        if (market.getPlugins().isEmpty()) {
            return market;
        }
        Map<String, PluginMarketVO.Item> versions = market.getPlugins().stream().collect(Collectors.toMap(
                item -> item.getPluginId() + "@" + item.getVersion(), Function.identity()));
        List<String> pluginIds = market.getPlugins().stream().map(PluginMarketVO.Item::getPluginId).distinct().toList();
        List<InstalledPlugin> local = installations.lambdaQuery()
                .select(InstalledPlugin::getPluginId, InstalledPlugin::getVersion, InstalledPlugin::getSha256)
                .eq(InstalledPlugin::getInstallSource, "market").in(InstalledPlugin::getPluginId, pluginIds).list();
        for (InstalledPlugin installation : local) {
            PluginMarketVO.Item item = versions.get(installation.getPluginId() + "@" + installation.getVersion());
            if (item != null && item.getSha256().equalsIgnoreCase(installation.getSha256())) {
                item.setInstalled(true);
            }
        }
        return market;
    }
}
