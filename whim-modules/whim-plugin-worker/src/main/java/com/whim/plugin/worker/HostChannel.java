package com.whim.plugin.worker;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 单次请求的长度前缀协议，仅在隔离进程内使用，禁止 Java 对象反序列化。
 */
@RequiredArgsConstructor
final class HostChannel {
    private final DataInputStream input;
    private final DataOutputStream output;
    @Getter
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
     * 将一次完整的消息发送至宿主。
     *
     * @param message 服务调用或最终结果
     * @throws IOException 通信失败
     */
    void send(Object message) throws IOException {
        byte[] bytes = mapper.writeValueAsBytes(message);
        output.writeInt(bytes.length);
        output.write(bytes);
        output.flush();
    }

    /**
     * 发送宿主能力请求并等待同一操作的结果。
     *
     * @param message 请求内容
     * @return 宿主返回的数据
     */
    synchronized JsonNode exchange(Object message) {
        try {
            send(message);
            return receive();
        } catch (IOException exception) {
            throw new IllegalStateException("宿主服务调用中断", exception);
        }
    }
}
