package com.whim.plugin.support;

import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import okhttp3.ConnectionPool;
import okhttp3.Dns;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Proxy;
import java.net.UnknownHostException;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 仅由宿主发起管理员逐项批准的固定 HTTPS 读取。禁止转发凭据、代理、重定向和动态参数。
 */
@Component
public final class PluginHttpGateway {
    private static final int MAX_BYTES = 256 * 1024;
    private static final JsonMapper JSON = JsonMapper.builder().enable(
            tools.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
            tools.jackson.databind.DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY).build();
    private final Semaphore slots = new Semaphore(4);
    private final OkHttpClient client = new OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .connectionPool(new ConnectionPool(0, 1, TimeUnit.SECONDS))
            .retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false)
            .connectTimeout(3, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS).build();

    /**
     * 清单与实际连接使用同一个解析器，禁止端口、IP、通配符、编码路径、参数及规范化歧义。
     *
     * @param value 清单中的完整地址
     * @return 已通过格式检查的地址
     */
    public static HttpUrl validateUrl(String value) {
        HttpUrl url = HttpUrl.parse(value);
        if (url == null || !url.isHttps() || !value.equals(url.toString()) || value.length() > 512
                || !value.matches("https://[a-z0-9.-]+/[a-zA-Z0-9_./-]*") || url.host().length() > 253
                || !url.host().matches("(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}")
                || url.host().endsWith(".localhost") || url.host().endsWith(".local")
                || url.host().endsWith(".internal") || url.encodedPath().contains("//")) {
            throw new IllegalArgumentException("网络申请须为固定的公网 HTTPS 域名和路径，不支持参数或跳转");
        }
        return url;
    }

    /**
     * 仅向传入的已授权地址读取有界 JSON，解析结果直接交给传输层，不做第二次独立域名解析。
     *
     * @param approvedUrl 由当前安装版本的已授权能力指定的地址
     * @return 纯 JSON 响应
     */
    public JsonNode getJson(String approvedUrl) {
        HttpUrl url = validateUrl(approvedUrl);
        if (!slots.tryAcquire()) {
            throw new ServiceException("插件网络请求繁忙");
        }
        try {
            OkHttpClient isolated = client.newBuilder().dns(host -> {
                if (!url.host().equals(host)) {
                    throw new UnknownHostException("网络请求偏离已批准的域名");
                }
                // 仅把经检查的 IPv4 地址交给连接层，避免 IPv6 映射、转换隧道或 DNS 重绑定改变实际目的地。
                List<InetAddress> addresses = Dns.SYSTEM.lookup(host).stream()
                        .filter(Inet4Address.class::isInstance).toList();
                if (addresses.isEmpty() || addresses.stream().anyMatch(address -> !isPublicAddress(address))) {
                    throw new UnknownHostException("域名未解析为允许的公网地址");
                }
                return addresses;
            }).build();
            Request request = new Request.Builder().url(url).get().header("Accept", "application/json")
                    .header("Accept-Encoding", "identity").build();
            try (Response response = isolated.newCall(request).execute()) {
                if (!response.isSuccessful() || response.body().contentLength() > MAX_BYTES) {
                    throw new ServiceException("授权地址未返回成功响应或响应过大");
                }
                byte[] bytes = response.body().byteStream().readNBytes(MAX_BYTES + 1);
                if (bytes.length == 0 || bytes.length > MAX_BYTES) {
                    throw new ServiceException("授权地址响应为空或超过 256 KiB");
                }
                return JSON.readTree(bytes);
            }
        } catch (UnknownHostException exception) {
            throw new AccessDeniedException("无法确认目标域名对应的公网地址，已拒绝请求");
        } catch (IOException | JacksonException exception) {
            throw new ServiceException("读取授权地址失败或响应不是有效 JSON");
        } finally {
            slots.release();
        }
    }

    /**
     * 排除本机接口、专用、共享、链路本地、文档、基准测试、组播及保留网段。
     *
     * @param address 连接层将使用的 IPv4 地址
     * @return 是否允许建立公网连接
     */
    private boolean isPublicAddress(InetAddress address) {
        byte[] bytes = address.getAddress();
        int first = Byte.toUnsignedInt(bytes[0]);
        int second = Byte.toUnsignedInt(bytes[1]);
        int third = Byte.toUnsignedInt(bytes[2]);
        if (first == 0 || first == 10 || first == 127 || first >= 224
                || first == 100 && second >= 64 && second <= 127
                || first == 169 && second == 254 || first == 172 && second >= 16 && second <= 31
                || first == 192 && (second == 168 || second == 0 && (third == 0 || third == 2)
                    || second == 88 && third == 99)
                || first == 198 && (second == 18 || second == 19 || second == 51 && third == 100)
                || first == 203 && second == 0 && third == 113 || "168.63.129.16".equals(address.getHostAddress())) {
            return false;
        }
        try {
            return NetworkInterface.getByInetAddress(address) == null;
        } catch (IOException exception) {
            return false;
        }
    }
}
