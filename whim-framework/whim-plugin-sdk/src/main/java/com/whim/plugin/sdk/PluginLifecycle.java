package com.whim.plugin.sdk;

/**
 * @author Jince
 * @date 2026/12/23
 * @description 可选生命周期回调。由插件 Spring Bean 实现，初始化逻辑应支持失败后重新执行。
 */
public interface PluginLifecycle {
    /**
     * 首次启用时在权限确认和表迁移之后初始化业务数据。
     */
    default void onInstall() {
    }

    /**
     * 每次启用或宿主重启时启动本版本资源。
     */
    default void onEnable() {
    }

    /**
     * 交接其他版本时执行，旧数据已经完成结构迁移。
     *
     * @param previousVersion 交接前的版本号
     */
    default void onUpgrade(String previousVersion) {
    }

    /**
     * 停用、切换或关闭宿主时释放插件资源。
     */
    default void onDisable() {
    }

    /**
     * 卸载运行中的版本时执行，禁止在回调中自行删除宿主管理的业务表。
     */
    default void onUninstall() {
    }
}
