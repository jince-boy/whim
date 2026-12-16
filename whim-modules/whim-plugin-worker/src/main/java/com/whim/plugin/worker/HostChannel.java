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
    private String requestId;
    private final JsonMapper mapper = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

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
        requestId = request.get("requestId").asString();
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

}
