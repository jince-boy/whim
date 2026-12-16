package com.whim.plugins.apppackage.model.dto;

import com.whim.plugin.sdk.PluginField;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 创建草稿的输入字段。
 */
public class ReleaseAddDTO extends PlatformDTO {
    public final PluginField versionName = text("versionName", "版本名称", 40);
    public final PluginField versionCode = integer("versionCode", "版本码").range(1, Integer.MAX_VALUE);
    public final PluginField minimumVersionCode = integer("minimumVersionCode", "最低支持版本码")
            .range(1, Integer.MAX_VALUE).initial(1);
    public final PluginField releaseNotes = text("releaseNotes", "更新说明", 2000);

    /**
     * 按平台启用附件格式约束。
     */
    public ReleaseAddDTO() {
        super(true);
    }
}
