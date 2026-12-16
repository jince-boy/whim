package com.whim.plugins.apppackage.model.dto;

import com.whim.plugin.sdk.PluginField;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 客户端当前版本。
 */
public final class ClientVersionDTO extends PlatformDTO {
    public final PluginField versionCode = integer("versionCode", "客户端版本码").range(0, Integer.MAX_VALUE);
}
