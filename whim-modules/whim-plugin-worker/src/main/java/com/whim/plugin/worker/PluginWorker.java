package com.whim.plugin.worker;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.JsonNode;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.Map;
import java.util.Objects;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 一个进程只承载一个安装版本，按顺序执行操作，管道关闭时停止插件。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PluginWorker {

    /**
     * 完成系统隔离后才接收清单。每次调用单独绑定授权和身份，禁止跨请求复用。
     *
     * @param arguments 宿主指定的启动阶段
     * @throws IOException 初始化隔离环境或读写管道失败
     */
    public static void main(String[] arguments) throws IOException {
        DataInputStream input = new DataInputStream(new BufferedInputStream(System.in));
        HostChannel channel = new HostChannel(input, new DataOutputStream(System.out));
        System.setOut(System.err);
        if ("Linux".equals(System.getProperty("os.name"))) {
            LinuxSandbox.restrictProcess(arguments);
        }
        // 在发出就绪信号前确认 JDK 能在受限环境中加载安全策略。
        java.security.Security.getProviders();
        JsonNode startup = channel.receiveRequest();
        // 详情页只验证运行器和系统隔离能力，不加载插件。
        if (!startup.has("manifest")) {
            channel.send(Map.of("type", "ready"));
            return;
        }
        try {
            PluginInstance instance = new PluginInstance(startup.get("manifest"));
            channel.send(Map.of("type", "ready"));
            while (true) {
                JsonNode request = channel.receiveRequest();
                if (request.has("stop")) {
                    return;
                }
                JsonNode result = instance.bindInput(request);
                channel.send(Map.of("type", "result", "data", result));
            }
        } catch (EOFException exception) {
            // 宿主正常关闭管道时一并退出，插件不得脱离宿主继续提供服务。
        } catch (IllegalArgumentException exception) {
            channel.send(Map.of("type", "invalid", "message", Objects.toString(exception.getMessage(), "插件请求无效")));
        } catch (Exception | LinkageError exception) {
            channel.send(Map.of("type", "failure"));
        }
    }
}
