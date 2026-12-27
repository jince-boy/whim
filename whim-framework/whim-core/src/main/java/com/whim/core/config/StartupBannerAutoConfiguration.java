package com.whim.core.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.web.context.WebApplicationContext;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 在 Web 应用就绪后统一输出启动结果和访问地址。
 */
@Slf4j
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class StartupBannerAutoConfiguration {

    /**
     * 根据实际监听的端口、地址和上下文路径展示服务入口。
     *
     * @param event 应用完成启动后的就绪事件
     */
    @EventListener
    public void logStartupBanner(ApplicationReadyEvent event) {
        if (!(event.getApplicationContext() instanceof WebApplicationContext context)
                || context.getServletContext() == null) {
            return;
        }
        Environment environment = context.getEnvironment();
        String port = environment.getProperty("local.server.port");
        if (port == null) {
            return;
        }
        String scheme = environment.getProperty("server.ssl.enabled", Boolean.class, false) ? "https" : "http";
        String suffix = ":" + port + context.getServletContext().getContextPath() + "/";
        String address = environment.getProperty("server.address");
        String localUrl = scheme + "://127.0.0.1" + suffix;
        String externalUrl = "";
        try {
            // 绑定指定网卡时只展示该地址，避免把仅监听回环的服务标成可从外部访问。
            InetAddress binding = address == null ? null : InetAddress.getByName(address);
            boolean wildcard = binding == null || binding.isAnyLocalAddress();
            InetAddress host = wildcard ? InetAddress.getLocalHost() : binding;
            String ip = host.getHostAddress();
            String url = scheme + "://" + (ip.contains(":") ? "[" + ip + "]" : ip) + suffix;
            if (!wildcard) {
                localUrl = url;
            } else if (!host.isLoopbackAddress()) {
                externalUrl = System.lineSeparator() + "外部地址  " + url;
            }
        } catch (UnknownHostException exception) {
            // 主机名解析失败时保留本地入口，不影响已经就绪的服务。
            log.debug("无法解析主机地址，仅展示本地访问地址");
        }
        log.info("""

                ------------------------------------------
                {} 启动成功
                本地地址  {}{}
                ------------------------------------------
                """, environment.getProperty("spring.application.name", "应用"), localUrl, externalUrl);
    }
}
