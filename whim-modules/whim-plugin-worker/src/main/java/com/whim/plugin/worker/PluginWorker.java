package com.whim.plugin.worker;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.JsonNode;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 一次性插件进程入口，标准输出专供二进制消息，插件日志与协议分离。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PluginWorker {

    /**
     * 处理一个已校验的归档，返回结果前关闭插件并清除临时文件。
     *
     * @param arguments 不接受插件提供的启动参数
     * @throws IOException 归档或管道读取失败
     */
    public static void main(String[] arguments) throws IOException {
        DataInputStream input = new DataInputStream(new BufferedInputStream(System.in));
        HostChannel channel = new HostChannel(input, new DataOutputStream(System.out));
        System.setOut(System.err);
        int length = input.readInt();
        if (length <= 0 || length > 64 * 1024 * 1024) {
            throw new IOException("插件归档长度无效");
        }
        Path archive = Files.createTempFile("plugin-", ".zip");
        try {
            try (OutputStream output = Files.newOutputStream(archive)) {
                byte[] buffer = new byte[16 * 1024];
                while (length > 0) {
                    int size = Math.min(buffer.length, length);
                    input.readFully(buffer, 0, size);
                    output.write(buffer, 0, size);
                    length -= size;
                }
            }
            JsonNode request = channel.receive();
            JsonNode result;
            try (PluginInstance instance = new PluginInstance(archive, request.get("manifest"), channel)) {
                result = request.has("operation") ? instance.invoke(request, channel)
                        : channel.getMapper().getNodeFactory().nullNode();
            }
            channel.send(Map.of("type", "result", "data", result));
        } catch (ConstraintViolationException exception) {
            String message = exception.getConstraintViolations().stream().map(ConstraintViolation::getMessage)
                    .sorted().findFirst().orElse("插件请求无效");
            channel.send(Map.of("type", "invalid", "message", message));
        } catch (IllegalArgumentException exception) {
            channel.send(Map.of("type", "invalid", "message", Objects.toString(exception.getMessage(), "插件请求无效")));
        } catch (Exception | LinkageError exception) {
            channel.send(Map.of("type", "failure"));
        } finally {
            Files.deleteIfExists(archive);
        }
    }
}
