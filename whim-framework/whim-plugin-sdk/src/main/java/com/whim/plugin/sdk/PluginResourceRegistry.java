package com.whim.plugin.sdk;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 当前插件实例的非 Spring 资源登记入口，关闭时按登记逆序回收。
 */
@FunctionalInterface
public interface PluginResourceRegistry {
    /**
     * 登记由本实例独占的资源，Spring 已管理销毁的 Bean 无须重复登记。
     *
     * @param resource 应当响应关闭和中断的资源
     */
    void register(AutoCloseable resource);
}
