package com.whim;

import com.whim.plugin.runtime.development.PluginRunnerCommand;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.net.InetAddress;
import java.net.UnknownHostException;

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
    static void main(String[] args) {
        // 运行器命令复用 JVM 内加载器，不启动 Web 服务或连接宿主业务库。
        if (args.length > 0 && "--plugin-runner".equals(args[0])) {
            int status = PluginRunnerCommand.run(args);
            if (status != 0) {
                System.exit(status);
            }
            return;
        }
        // JDK 仅在首次初始化代理选择器时读取此开关，须在 Spring 和 HTTP 客户端启动前设置。
        System.getProperties().putIfAbsent("java.net.useSystemProxies", "true");
        ConfigurableApplicationContext run = SpringApplication.run(WhimApplication.class, args);
        ConfigurableEnvironment environment = run.getEnvironment();
        String address;
        try {
            address = InetAddress.getLocalHost().getHostAddress();
        } catch (UnknownHostException exception) {
            // 隔离网络可能没有主机名解析服务，地址展示失败不应中断已启动的宿主。
            LoggerFactory.getLogger(WhimApplication.class).info("应用已启动，本地地址 http://localhost:{}",
                    environment.getProperty("server.port"));
            return;
        }
        LoggerFactory.getLogger(WhimApplication.class).info("""
                        
                        ------------------------------------------
                        本地地址: \thttp://localhost:{}
                        外部地址: \thttp://{}:{}
                        ------------------------------------------
                        """,
                environment.getProperty("server.port"),
                address,
                environment.getProperty("server.port"));
    }

}
