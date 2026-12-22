package com.whim.plugin.sdk;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 独立插件工程的构建入口。宿主只读取构建后的声明。
 */
@FunctionalInterface
public interface WhimPlugin {

    /**
     * 注册当前版本提供的操作。
     *
     * @param registry 本次构建的操作注册表
     */
    void start(PluginOperationRegistry registry);
}
