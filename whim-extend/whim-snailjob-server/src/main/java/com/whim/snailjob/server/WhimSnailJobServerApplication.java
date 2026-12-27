package com.whim.snailjob.server;

import com.aizuda.snailjob.server.SnailJobServerApplication;
import com.whim.core.config.LoginSecurityAutoConfiguration;
import com.whim.core.config.RequestEncryptionCoreAutoConfiguration;
import com.whim.core.config.ThreadPoolAutoConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 独立启动 SnailJob 调度中心及其管理控制台。
 */
// 调度中心只复用核心工具，登录与线程调度由 SnailJob 自己管理。
@SpringBootApplication(exclude = {
        LoginSecurityAutoConfiguration.class,
        RequestEncryptionCoreAutoConfiguration.class,
        ThreadPoolAutoConfiguration.class
})
@Import(SnailJobServerApplication.class)
@EnableConfigurationProperties(SnailJobInitialization.class)
public class WhimSnailJobServerApplication {

    /**
     * 启动调度服务，使用独立的 Web 端口和调度数据库。
     *
     * @param args 启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(WhimSnailJobServerApplication.class, args);
    }
}
