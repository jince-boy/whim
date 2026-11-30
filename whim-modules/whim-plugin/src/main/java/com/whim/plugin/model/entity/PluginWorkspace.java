package com.whim.plugin.model.entity;

import lombok.Data;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 按插件标识保存独立的业务数据库快照。
 */
@Data
public class PluginWorkspace {
    private Long id;
    private String pluginId;
    private byte[] databaseImage;
}
