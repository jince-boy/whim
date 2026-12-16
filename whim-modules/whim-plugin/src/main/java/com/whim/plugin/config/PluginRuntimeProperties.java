package com.whim.plugin.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Set;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 插件市场仓库和宿主审核过的数据库访问包摘要。
 */
@Getter
@Setter
@ConfigurationProperties("whim.plugin")
public class PluginRuntimeProperties {
    private String marketRepository;
    private Set<String> databaseDigests = Set.of();
}
