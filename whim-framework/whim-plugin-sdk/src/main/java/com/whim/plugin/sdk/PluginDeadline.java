package com.whim.plugin.sdk;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 当前插件请求的协作式超时检查入口。
 */
@FunctionalInterface
public interface PluginDeadline {
    /**
     * 在长循环、分批处理或调用外部服务前检查当前请求，超时抛出异常以终止业务事务。
     */
    void check();
}
