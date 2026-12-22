package com.whim.plugin.worker;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 按请求标识区分多次调用的长度前缀协议，仅在隔离进程内使用，禁止 Java 对象反序列化。
 */
@RequiredArgsConstructor
final class HostChannel {
    private final DataInputStream input;
    private final DataOutputStream output;
    private final Thread owner = Thread.currentThread();
    private String requestId;
    private final JsonMapper mapper = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    /**
     * 读取一条有界的消息。
     *
     * @return 解码后的消息
     * @throws IOException 消息格式或长度无效
     */
    JsonNode receive() throws IOException {
        int length = input.readInt();
        if (length < 1 || length > 2_097_152) {
            throw new IOException("宿主响应长度无效");
        }
        byte[] bytes = new byte[length];
        input.readFully(bytes);
        return mapper.readTree(bytes);
    }

    /**
     * 接收新请求，所有回调和结束帧必须携带本次请求的随机标识。
     *
     * @return 本次请求
     * @throws IOException 读取管道失败
     */
    JsonNode receiveRequest() throws IOException {
        JsonNode request = receive();
        requestId = request.path("requestId").asString("");
        if (!requestId.matches("[a-fA-F0-9]{32}")) {
            throw new IOException("宿主请求标识无效");
        }
        return request;
    }

    /**
     * 将一次完整的消息发送至宿主。
     *
     * @param message 服务调用或最终结果
     * @throws IOException 通信失败
     */
    void send(Object message) throws IOException {
        byte[] bytes = mapper.writeValueAsBytes(Map.of("requestId", requestId, "message", message));
        if (bytes.length > 2_097_152) {
            throw new IOException("插件响应超过大小限制");
        }
        output.writeInt(bytes.length);
        output.write(bytes);
        output.flush();
    }

    /**
     * 在当前操作的管道上请求一项宿主服务，禁止启动或停止阶段借用用户授权。
     *
     * @param service 服务标识
     * @param input 参数
     * @return 宿主返回的数据
     * @throws IOException 管道已关闭或回调响应无效
     * @throws IllegalArgumentException 宿主拒绝本次业务请求
     */
    JsonNode call(String service, Object input) throws IOException {
        if (Thread.currentThread() != owner) {
            throw new IOException("宿主能力仅允许在本次请求线程使用");
        }
        send(Map.of("type", "host", "service", service, "input", input));
        JsonNode response = receive();
        if (!requestId.equals(response.path("requestId").asString(""))) {
            throw new IOException("插件服务响应与当前操作不匹配");
        }
        // 用普通业务异常结束当前调用。具体拒绝原因由宿主返回，不向插件暴露内部信息。
        if (response.path("rejected").asBoolean(false)) {
            throw new IllegalArgumentException("宿主拒绝本次服务请求");
        }
        if (!response.has("data")) {
            throw new IOException("插件服务响应缺少数据");
        }
        return response.get("data");
    }

}
