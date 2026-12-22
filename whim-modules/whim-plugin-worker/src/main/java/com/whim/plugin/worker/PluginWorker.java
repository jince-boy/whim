package com.whim.plugin.worker;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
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
     * 完成系统隔离后才接收任务，进程启动后不能切换插件类型或入口。
     *
     * @param arguments 宿主指定的启动阶段
     * @throws IOException 初始化隔离环境或读写管道失败
     */
    public static void main(String[] arguments) throws IOException {
        DataInputStream input = new DataInputStream(new BufferedInputStream(System.in));
        HostChannel channel = new HostChannel(input, new DataOutputStream(System.out));
        // 插件日志不能混入协议。Windows 的受限进程不继承宿主控制台。
        System.setOut(System.err);
        if ("Linux".equals(System.getProperty("os.name"))) {
            LinuxSandbox.restrictProcess(arguments);
        }
        // 在发出就绪信号前确认 JDK 能在受限环境中加载安全策略。
        java.security.Security.getProviders();
        JsonNode startup = channel.receiveRequest();
        if ("java".equals(startup.path("runtime").asString(""))) {
            runJavaPlugin(channel, startup);
            return;
        }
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

    /**
     * 维护单个 Java 插件实例，保留有效请求之间的容器状态，通信中断时释放全部资源。
     *
     * @param channel 仅供宿主使用的管道
     * @param startup 当前安装包的入口和允许调用的控制器清单
     * @throws IOException 回传失败或无法关闭管道
     */
    static void runJavaPlugin(HostChannel channel, JsonNode startup) throws IOException {
        try (SpringPlugin plugin = new SpringPlugin(channel)) {
            plugin.start(startup);
            channel.send(Map.of("type", "ready", "digest", startup.get("digest")));
            while (true) {
                JsonNode request = channel.receiveRequest();
                if (request.path("stop").asBoolean(false)) {
                    return;
                }
                if (request.path("health").asBoolean(false)) {
                    channel.send(Map.of("type", "ready", "digest", startup.get("digest")));
                    continue;
                }
                try {
                    channel.send(Map.of("type", "result", "data", plugin.invoke(request)));
                } catch (DataAccessException | TransactionException exception) {
                    // Spring 已结束本次调用。只返回错误类别，不重试可能已写入的业务操作。
                    channel.send(Map.of("type", "databaseError"));
                } catch (IllegalArgumentException exception) {
                    channel.send(Map.of("type", "invalid", "message", Objects.toString(exception.getMessage(), "插件参数错误")));
                }
            }
        } catch (EOFException exception) {
            // 宿主已关闭管道，不能继续处理请求。
        } catch (Exception | LinkageError exception) {
            // 不把第三方异常正文或堆栈作为可信输出回传。
            Throwable cause = exception;
            for (int depth = 0; depth < 12 && cause.getCause() != null; depth++) {
                cause = cause.getCause();
            }
            StackTraceElement[] frames = cause.getStackTrace();
            String location = frames.length == 0 ? "" : "@" + frames[0].getClassName() + "." + frames[0].getMethodName();
            if (cause instanceof ClassNotFoundException && cause.getMessage() != null
                    && cause.getMessage().matches("[a-zA-Z0-9.$_]{1,150}")) {
                location = "@" + cause.getMessage();
            }
            channel.send(Map.of("type", "failure", "error", cause.getClass().getSimpleName() + location));
        }
    }
}
