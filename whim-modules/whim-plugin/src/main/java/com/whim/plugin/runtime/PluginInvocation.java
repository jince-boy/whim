package com.whim.plugin.runtime;

import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.DataAccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.core.exception.UnauthenticatedException;
import com.whim.plugin.config.PluginRuntimeProperties.Database;
import com.whim.plugin.config.PluginRuntimeProperties.JavaGrant;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 一次调用独占的能力边界。只允许当前摘要获准的宿主服务和指定插件库连接。
 */
@RequiredArgsConstructor
final class PluginInvocation implements AutoCloseable {
    private static final int MAX_DATABASE_BYTES = 8 * 1024 * 1024;
    private static final int MAX_BLOCK_BYTES = 64 * 1024;
    private final JavaGrant grant;
    private final PluginHostServices host;
    private final String digest;
    private int serviceCalls;
    private int connections;
    private int transferred;
    private Socket socket;
    @Getter
    private RuntimeException rejection;

    /**
     * 分派一次受控回调，服务端只接受结构化参数，拒绝插件自报目标地址或用户身份。
     *
     * @param frame 进程的回调帧
     * @param deadline 原始请求截止时间
     * @return 回调结果，宿主拒绝本次业务请求时返回空值
     * @throws IOException 能力未授权或数据格式异常
     */
    Object call(JsonNode frame, long deadline) throws IOException {
        // 即使插件捕获了拒绝异常，本次请求也不能再使用其他服务或提交数据库事务。
        if (rejection != null) {
            return null;
        }
        String service = frame.path("service").asString("");
        JsonNode input = frame.path("input");
        if (grant == null) {
            throw new IOException("未授予插件宿主能力");
        }
        if (service.startsWith("database.") && grant.getDatabase() != null) {
            return transport(service, input, deadline);
        }
        // 启动和本地命令没有用户身份，只开放显式授权的私有库。
        if (host == null || ++serviceCalls > 16 || !grant.getServices().contains(service)) {
            throw new IOException("插件访问未授权的宿主服务或调用次数超限");
        }
        try {
            return host.invoke(service, input, digest);
        } catch (AccessDeniedException | DataAccessDeniedException | UnauthenticatedException
                 | ServiceException | IllegalArgumentException exception) {
            // 只在宿主保留原始异常，断开独立库连接使未提交的写入回滚。
            rejection = exception;
            close();
            return null;
        }
    }

    /**
     * 仅传输插件私有库的驱动数据，连接目标由宿主绑定。每次请求同时最多持有一个连接。
     *
     * @param service 连接操作
     * @param input 数据块或期望长度
     * @param deadline 请求截止时间
     * @return 操作结果
     * @throws IOException 未建立连接、通信失败或达到配额
     */
    private Object transport(String service, JsonNode input, long deadline) throws IOException {
        int timeout = (int) Math.clamp(TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()), 1, 5000);
        if ("database.open".equals(service) && socket == null && ++connections <= 16 && transferred < MAX_DATABASE_BYTES) {
            Database database = grant.getDatabase();
            socket = new Socket();
            socket.connect(new InetSocketAddress(database.getHost(), database.getPort()), timeout);
            socket.setTcpNoDelay(true);
            return true;
        }
        if (socket == null) {
            throw new IOException("插件数据库连接无效");
        }
        // 按解码后的双向字节数计费，最后一块不得突破单次请求的总限额。
        int available = Math.min(MAX_BLOCK_BYTES, MAX_DATABASE_BYTES - transferred);
        switch (service) {
            case "database.read" -> {
                int length = input.asInt(0);
                if (length < 1 || length > MAX_BLOCK_BYTES || available == 0) {
                    throw new IOException("插件数据库读取长度无效");
                }
                socket.setSoTimeout(timeout);
                byte[] buffer = new byte[Math.min(available, length)];
                int count = socket.getInputStream().read(buffer);
                if (count <= 0) {
                    throw new IOException("插件数据库连接已关闭");
                }
                transferred += count;
                return Base64.getEncoder().encodeToString(Arrays.copyOf(buffer, count));
            }
            case "database.write" -> {
                if (!input.isString() || input.asString().length() > 87384) {
                    throw new IOException("插件数据库写入长度无效");
                }
                byte[] bytes = Base64.getDecoder().decode(input.asString());
                if (bytes.length < 1 || bytes.length > available) {
                    throw new IOException("插件数据库写入长度超过限额");
                }
                transferred += bytes.length;
                socket.getOutputStream().write(bytes);
                return true;
            }
            case "database.close" -> {
                close();
                return true;
            }
            default -> throw new IOException("无法识别插件数据库传输指令");
        }
    }

    /**
     * 业务返回、超时或进程退出时均关闭连接，未提交的事务不能跨请求保留。
     *
     * @throws IOException 关闭连接失败
     */
    @Override
    public void close() throws IOException {
        if (socket != null) {
            socket.close();
            socket = null;
        }
    }
}
