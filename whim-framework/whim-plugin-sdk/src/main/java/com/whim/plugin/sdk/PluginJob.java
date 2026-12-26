package com.whim.plugin.sdk;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 由宿主按清单调度的无用户身份任务。
 */
public interface PluginJob {
    /**
     * 运行一次业务任务，不将登录身份传入后台线程。
     */
    void run();
}
