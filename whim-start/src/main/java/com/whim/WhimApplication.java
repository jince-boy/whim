package com.whim;

import com.whim.plugin.config.PluginHostConfiguration;
import com.whim.plugin.runtime.development.PluginRunnerCommand;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.AutoConfigurationExcludeFilter;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * @author Jince
 * @date 2026/11/15
 * @description 应用启动与任务调度入口。
 */
@SpringBootApplication
// 保留 Spring Boot 默认的两项过滤器，插件服务和入口只由带总开关的配置装配。
@ComponentScan(excludeFilters = {
        @ComponentScan.Filter(type = FilterType.CUSTOM, classes = TypeExcludeFilter.class),
        @ComponentScan.Filter(type = FilterType.CUSTOM, classes = AutoConfigurationExcludeFilter.class),
        @ComponentScan.Filter(type = FilterType.REGEX, pattern = "com\\.whim\\.(?:controller\\.)?plugin\\..*")
})
@Import(PluginHostConfiguration.class)
@EnableScheduling
public class WhimApplication {
    /**
     * 启动业务应用或执行独立插件运行器命令。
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
        SpringApplication.run(WhimApplication.class, args);
    }
}
