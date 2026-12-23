package com.whim.plugin.model.vo;

import lombok.Data;
import lombok.Value;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 插件市场的公开仓库与可安装版本。
 */
@Value
public class PluginMarketVO {
    String repositoryUrl;
    boolean catalogAvailable;
    List<Item> plugins;

    /**
     * @author Jince
     * @date 2026/12/02
     * @description 仓库发布的插件版本及当前部署的安装状态。
     */
    @Data
    public static class Item {
        private final String pluginId;
        private final String name;
        private final String version;
        private final String description;
        private final String downloadUrl;
        private final String sha256;
        private String icon;
        private String logo;
        private boolean installed;
    }
}
