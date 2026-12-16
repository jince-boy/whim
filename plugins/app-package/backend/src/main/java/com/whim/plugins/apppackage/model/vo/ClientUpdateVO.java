package com.whim.plugins.apppackage.model.vo;

import com.whim.plugin.sdk.PluginCondition;
import com.whim.plugin.sdk.PluginResult;
import com.whim.plugin.sdk.PluginStatement;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 公开更新结果，下载地址只能由宿主提供。
 */
public final class ClientUpdateVO extends PluginResult {

    /**
     * 组合版本信息并仅向需要更新的客户端返回下载地址。
     *
     * @param current 当前可分发版本
     * @param available 有新版本
     * @param forced 低于最低支持版本
     */
    public ClientUpdateVO(PluginStatement current, PluginCondition available, PluginCondition forced) {
        addField("updateAvailable", available);
        addField("forceUpdate", forced);
        addField("versionName", current.column("version_name"));
        addField("versionCode", current.column("version_code"));
        addField("minimumVersionCode", current.column("minimum_version_code"));
        addField("releaseNotes", current.column("release_notes"));
        addDownload("downloadUrl", "download", available);
    }
}
