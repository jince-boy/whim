package com.whim.plugin.runtime;

import com.whim.core.utils.IdUtils;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 一个安装版本独享的进程和管道。每次仅允许一个请求占用管道。
 */
@Slf4j
final class PluginProcess implements AutoCloseable {
    private static final int MAX_MESSAGE_BYTES = 2_097_152;
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    @Getter
    private final ProcessHandle handle;
    private final Path directory;
    private final DataInputStream input;
    private final DataOutputStream output;
    private final Runnable release;
    @Setter
    private Runnable releaseDatabase;
    // Windows 的原生阻塞管道会占住虚拟线程载体，每个受限进程只需一个专用通信线程。
    private final ExecutorService transfers = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("whim-plugin-pipe").factory());
    private String requestId;
    private boolean closed;

    /**
     * 绑定宿主保留的两端管道和系统资源。
     *
     * @param handle 子进程句柄
     * @param directory 进程只读目录
     * @param source 子进程的标准输出
     * @param target 子进程的标准输入
     * @param release 系统句柄清理操作
     */
    PluginProcess(ProcessHandle handle, Path directory, InputStream source, OutputStream target, Runnable release) {
        this.handle = handle;
        this.directory = directory;
        input = new DataInputStream(new BufferedInputStream(source));
        output = new DataOutputStream(new BufferedOutputStream(target));
        this.release = release;
    }

    /**
     * 绑定新请求，拒绝上一轮残留或提前写入的回调。
     *
     * @param request 宿主发起的请求
     * @param deadline 单次操作的截止时间
     * @return 第一条插件消息
     * @throws IOException 连接或协议异常
     */
    JsonNode request(Map<String, Object> request, long deadline) throws IOException {
        requestId = IdUtils.uuid32();
        request.put("requestId", requestId);
        return exchange(request, deadline);
    }

    /**
     * 在原调用线程上处理已授权的宿主访问，确保登录上下文不会丢失或流入通信线程。
     *
     * @param request 插件业务请求
     * @param deadline 包含所有回调的截止时间
     * @param services 本次调用获准的系统服务和数据库
     * @return 最终业务响应
     * @throws IOException 超时、回调超限或协议异常
     */
    JsonNode invoke(Map<String, Object> request, long deadline, PluginInvocation services) throws IOException {
        JsonNode response = request(request, deadline);
        int calls = 0;
        while ("host".equals(response.path("type").asString(""))) {
            if (++calls > 1024 || System.nanoTime() >= deadline) {
                throw new IOException("插件回调超过次数或时间限制");
            }
            JsonNode frame = response;
            // 数据库传输受同一总超时约束，业务服务必须留在原认证线程。
            Object data = frame.path("service").asString("").startsWith("database.")
                    ? transfer(() -> services.call(frame, deadline), deadline) : services.call(frame, deadline);
            // 拒绝也必须应答并读取同一请求的结束帧，避免下一位用户收到上一请求的结果。
            response = services.getRejection() == null
                    ? exchange(Map.of("requestId", requestId, "data", data), deadline)
                    : exchange(Map.of("requestId", requestId, "rejected", true), deadline);
        }
        return response;
    }

    /**
     * 发送单次请求并读取唯一响应，通信线程只接触管道。
     *
     * @param response 要写给子进程的内容数据
     * @param deadline 截止时间
     * @return 经过关联校验的请求或响应
     * @throws IOException 传输、超时或协议异常
     */
    private JsonNode exchange(Object response, long deadline) throws IOException {
        return transfer(() -> {
            send(response);
            int size = input.readInt();
            if (size < 1 || size > MAX_MESSAGE_BYTES) {
                throw new IOException("插件响应长度无效");
            }
            byte[] bytes = new byte[size];
            input.readFully(bytes);
            JsonNode frame = MAPPER.readTree(bytes);
            if (!requestId.equals(frame.path("requestId").asString("")) || !frame.path("message").isObject()) {
                throw new IOException("插件响应与当前请求不匹配");
            }
            return frame.get("message");
        }, deadline);
    }

    /**
     * 限制发送内容的大小并及时刷新管道。
     *
     * @param message 宿主请求或回调结果
     * @throws IOException 消息过大或管道不可用
     */
    private void send(Object message) throws IOException {
        byte[] bytes = MAPPER.writeValueAsBytes(message);
        if (bytes.length > MAX_MESSAGE_BYTES) {
            throw new IOException("宿主响应超过大小限制");
        }
        output.writeInt(bytes.length);
        output.write(bytes);
        output.flush();
    }

    /**
     * 超时后先结束子进程以唤醒阻塞的系统调用，再由调用方回收句柄。
     *
     * @param action 管道操作
     * @param deadline 截止时间
     * @param <T> 返回类型
     * @return 操作结果
     * @throws IOException 管道异常或操作超时
     */
    private <T> T transfer(Callable<T> action, long deadline) throws IOException {
        if (deadline <= System.nanoTime()) {
            throw new IOException("插件执行超时");
        }
        Future<T> task = transfers.submit(action);
        try {
            T result = task.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            if (System.nanoTime() >= deadline) {
                throw new IOException("插件执行超时");
            }
            return result;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("插件调用已取消", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new IOException("插件管道异常或执行超时", exception);
        } finally {
            if (!task.isDone()) {
                handle.destroyForcibly();
                task.cancel(true);
            }
        }
    }

    /**
     * 正常回收时允许插件执行停止回调，不允许插件无限阻塞停用操作。
     */
    void stop() {
        if (!closed && handle.isAlive()) {
            try {
                transfer(() -> {
                    send(Map.of("requestId", IdUtils.uuid32(), "stop", true));
                    return handle.onExit().get(2, TimeUnit.SECONDS);
                }, System.nanoTime() + TimeUnit.SECONDS.toNanos(2));
            } catch (IOException exception) {
                log.debug("插件未在停用期限内正常退出，进程号={}", handle.pid());
            }
        }
        close();
    }

    /**
     * 异常时丢弃全部通信状态，绝不重放已经交给插件的操作。
     */
    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            if (handle.isAlive()) {
                handle.destroyForcibly();
                handle.onExit().get(2, TimeUnit.SECONDS);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException exception) {
            log.warn("等待插件子进程退出失败，进程号={}", handle.pid());
        } finally {
            transfers.shutdownNow();
            if (releaseDatabase != null) {
                releaseDatabase.run();
            }
            release.run();
            try {
                FileSystemUtils.deleteRecursively(directory);
            } catch (IOException exception) {
                log.warn("回收插件只读目录失败，目录={}", directory, exception);
            }
        }
    }
}
