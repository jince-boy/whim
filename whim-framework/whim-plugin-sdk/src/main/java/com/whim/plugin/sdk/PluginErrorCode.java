package com.whim.plugin.sdk;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 插件调用方可识别的稳定错误码，协议使用枚举名称。
 */
public enum PluginErrorCode {

    /** 插件未申请此能力，或安装管理员尚未批准或已撤销。 */
    CAPABILITY_NOT_GRANTED,

    /** 当前操作者无权执行该操作。 */
    OPERATION_FORBIDDEN,

    /** 插件当前未启用。 */
    PLUGIN_DISABLED,

    /** 宿主与插件缺少共同支持的平台 API 版本。 */
    INCOMPATIBLE_API_VERSION
}
