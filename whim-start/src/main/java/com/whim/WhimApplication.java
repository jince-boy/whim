package com.whim;

import lombok.SneakyThrows;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.net.InetAddress;

/**
 * @author Jince
 * @date 2026/11/15
 * @description 应用启动与任务调度入口。
 */
@SpringBootApplication
@EnableScheduling
public class WhimApplication {
    /**
     * 启动应用并输出访问地址。
     *
     * @param args 启动参数
     */
    @SneakyThrows
    static void main(String[] args) {
        // JDK 仅在首次初始化代理选择器时读取此开关，须在 Spring 和 HTTP 客户端启动前设置。
        System.getProperties().putIfAbsent("java.net.useSystemProxies", "true");
        ConfigurableApplicationContext run = SpringApplication.run(WhimApplication.class, args);
        ConfigurableEnvironment environment = run.getEnvironment();
        LoggerFactory.getLogger(WhimApplication.class).info("""
                        
                        ------------------------------------------
                        本地地址: \thttp://localhost:{}
                        外部地址: \thttp://{}:{}
                        ------------------------------------------
                        """,
                environment.getProperty("server.port"),
                InetAddress.getLocalHost().getHostAddress(),
                environment.getProperty("server.port"));
    }

}
