package com.whim.plugin.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 官方仓库地址和插件运行限制。
 */
@Getter
@Setter
@ConfigurationProperties("whim.plugin")
public class PluginRuntimeProperties {
    private RuntimeLimits runtime = new RuntimeLimits();
    /** 按插件标识覆盖指定项，其余选项沿用全局值。 */
    private Map<String, RuntimeLimits> limits = Map.of();
    private String marketRepository;

    /**
     * @author Jince
     * @date 2026/12/26
     * @description 插件并发及协作式超时配置。
     */
    @Getter
    @Setter
    public static class RuntimeLimits {
        private Integer maxConcurrentRequests;
        private Integer failureThreshold;
        private Duration circuitDuration;
        private Duration slowThreshold;
        private Duration requestTimeout;
        private Duration startupTimeout;
        private Duration shutdownTimeout;
    }
}
