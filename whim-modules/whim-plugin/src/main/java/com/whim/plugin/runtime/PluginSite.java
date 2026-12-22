package com.whim.plugin.runtime;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.whim.core.exception.ServiceException;
import com.whim.plugin.config.PluginRuntimeProperties;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 仅从版本域名向管理后台提供已启用插件的原生模块及样式资源。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginSite {
    private static final Map<String, String> MEDIA = Map.ofEntries(
            Map.entry("js", "text/javascript; charset=utf-8"),
            Map.entry("mjs", "text/javascript; charset=utf-8"), Map.entry("css", "text/css; charset=utf-8"),
            Map.entry("json", "application/json"), Map.entry("woff", "font/woff"), Map.entry("woff2", "font/woff2"),
            Map.entry("ttf", "font/ttf"), Map.entry("jpg", "image/jpeg"), Map.entry("svg", "image/svg+xml"),
            Map.entry("ico", "image/x-icon"));
    private final PluginRuntimeProperties properties;
    private final java.util.Optional<PluginDevelopment> development;
    private final Map<String, Map<String, byte[]>> published = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Semaphore slots = new Semaphore(32);
    private HttpServer server;

    /**
     * 只允许明确分配的 HTTPS 域名和本机开发地址，不使用请求头推断宿主来源。
     *
     * @param digest 安装包摘要
     * @return 插件独占来源
     */
    public String getOrigin(String digest) {
        if (development.isPresent() && development.get().matches(digest)) {
            return "http://127.0.0.1:5174";
        }
        String pattern = properties.getSiteOrigin();
        String admin = properties.getAdminOrigin();
        if (pattern == null || admin == null || !pattern.matches("https?://\\{digest}\\.[a-z0-9.-]+(:[0-9]{1,5})?")
                || !admin.matches("https?://[a-zA-Z0-9.-]+(:[0-9]{1,5})?")) {
            throw new IllegalArgumentException("请配置插件资源地址模板和管理后台来源");
        }
        String origin = pattern.replace("{digest}", digest.substring(0, 40));
        URI site = URI.create(origin);
        URI host = URI.create(admin);
        if (site.getHost() == null || host.getHost() == null || site.getHost().equalsIgnoreCase(host.getHost())
                || !"https".equals(site.getScheme()) && !site.getHost().endsWith(".localhost")
                || !"https".equals(host.getScheme()) && !java.util.Set.of("localhost", "127.0.0.1").contains(host.getHost())) {
            throw new IllegalArgumentException("插件资源须使用独立域名，非本机环境须使用 HTTPS");
        }
        return origin;
    }

    /**
     * 首次启用页面时启动独立监听器，端口不可用则拒绝开放插件。
     *
     * @param digest 将要发布的摘要
     */
    public synchronized void prepare(String digest) {
        getOrigin(digest);
        if (server != null) {
            return;
        }
        try {
            HttpServer listener = HttpServer.create(new InetSocketAddress(properties.getSiteBind(), properties.getSitePort()), 32);
            listener.setExecutor(executor);
            listener.createContext("/", this::serve);
            listener.start();
            server = listener;
        } catch (IOException exception) {
            throw new ServiceException("插件资源监听失败，请检查绑定地址和端口", exception);
        }
    }

    /**
     * 只在启用事务提交后发布该版本的静态文件。
     *
     * @param release 已核验的发布包
     */
    public void publish(JavaPluginPackage release) {
        if (!release.getPages().isEmpty() && development.filter(local -> local.matches(release.getDigest())).isEmpty()) {
            published.put(URI.create(getOrigin(release.getDigest())).getAuthority(), release.getResources());
        }
    }

    /**
     * 撤销指定版本的所有静态资源。
     *
     * @param digest 归档摘要
     */
    public void revoke(String digest) {
        published.keySet().removeIf(host -> host.startsWith(digest.substring(0, 40) + "."));
    }

    /**
     * 在单独端口按准确域名和原始路径读取内存资源，不回退到文件系统或后台接口。
     *
     * @param exchange 浏览器资源请求
     * @throws IOException 资源输出失败
     */
    private void serve(HttpExchange exchange) throws IOException {
        try (exchange) {
            String host = exchange.getRequestHeaders().getFirst("Host");
            String path = exchange.getRequestURI().getRawPath();
            Map<String, byte[]> files = host == null ? null : published.get(host.toLowerCase(Locale.ROOT));
            byte[] content = files == null ? null : files.get("frontend" + path);
            if (content == null || path.endsWith(".html") || !"GET".equals(exchange.getRequestMethod()) || !slots.tryAcquire()) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            try {
                String suffix = path.substring(path.lastIndexOf('.') + 1);
                exchange.getResponseHeaders().set("Content-Type", MEDIA.getOrDefault(suffix, "image/" + suffix));
                exchange.getResponseHeaders().set("Cache-Control", "no-store");
                exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
                exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
                // 浏览器直接从当前版本导入模块，不转发后台凭据，也不反射任意 Origin。
                exchange.getResponseHeaders().set("Access-Control-Allow-Origin", properties.getAdminOrigin());
                exchange.getResponseHeaders().set("Cross-Origin-Resource-Policy", "cross-origin");
                exchange.getResponseHeaders().set("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=(), usb=()");
                // 此策略限制直接打开的静态文档。导入后的模块遵循管理后台自身的策略。
                exchange.getResponseHeaders().set("Content-Security-Policy",
                        "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; sandbox");
                exchange.sendResponseHeaders(200, content.length);
                exchange.getResponseBody().write(content);
            } finally {
                slots.release();
            }
        }
    }

    /**
     * 宿主退出时停止接收站点请求并释放静态资源。
     */
    @PreDestroy
    public synchronized void close() {
        if (server != null) {
            server.stop(1);
        }
        published.clear();
        executor.shutdownNow();
    }
}
