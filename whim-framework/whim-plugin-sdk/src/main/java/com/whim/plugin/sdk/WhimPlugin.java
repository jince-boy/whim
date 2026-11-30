package com.whim.plugin.sdk;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 插件清单中 backendEntry 指定的 Java 入口，由运行器在启用时创建。
 */
public interface WhimPlugin {

    /**
     * 注册当前插件版本提供的操作，并准备启用期间使用的资源。
     * 运行器在此方法成功返回后才开放调用入口。
     *
     * @param registry 本次启用专用的操作注册表
     */
    void start(PluginOperationRegistry registry);

    /**
     * 释放本次启用期间创建的资源。实现须能处理启动中途失败后已分配的资源。
     */
    void stop();
}
