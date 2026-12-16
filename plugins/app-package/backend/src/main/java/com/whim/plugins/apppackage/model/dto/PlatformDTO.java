package com.whim.plugins.apppackage.model.dto;

import com.whim.plugin.sdk.PluginField;
import com.whim.plugin.sdk.PluginRequest;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 按发布平台选择发行记录，上传时由宿主按平台检查后缀。
 */
public class PlatformDTO extends PluginRequest {
    public final PluginField platform = text("platform", "客户端平台", 16);

    /**
     * 声明可供客户端和列表选择的平台。
     */
    public PlatformDTO() {
        this(false);
    }

    /**
     * 在草稿操作中额外限制上传文件类型。
     *
     * @param upload 是否包含附件上传
     */
    protected PlatformDTO(boolean upload) {
        platform.option("ANDROID", "安卓", upload ? new String[]{".apk"} : new String[0])
                .option("HARMONY", "鸿蒙", upload ? new String[]{".app", ".hap"} : new String[0])
                .option("IOS", "iOS", upload ? new String[]{".ipa"} : new String[0])
                .option("WINDOWS", "Windows", upload ? new String[]{".exe", ".msi", ".msix",
                        ".msixbundle", ".appx", ".appxbundle", ".zip"} : new String[0]);
    }
}
