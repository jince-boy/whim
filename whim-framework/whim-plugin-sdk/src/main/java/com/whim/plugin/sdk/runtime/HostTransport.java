package com.whim.plugin.sdk.runtime;

import tools.jackson.databind.JsonNode;

import java.io.IOException;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 由独立运行器实现的同步请求通道。
 */
@FunctionalInterface
public interface HostTransport {
    /**
     * 在本次业务调用内请求已授权的宿主操作。
     *
     * @param service 服务授权码
     * @param input 受限的请求参数
     * @return 宿主返回的结构化结果
     * @throws IOException 传输中断或调用被拒绝
     */
    JsonNode call(String service, Object input) throws IOException;
}
