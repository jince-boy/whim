package com.whim.plugin.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 插件市场仓库、运行器命令和私有附件目录。
 */
@Data
@ConfigurationProperties("whim.plugin")
public class PluginRuntimeProperties {
    private String marketRepository;
    private String python = System.getProperty("os.name").startsWith("Windows") ? "py" : "python3";
    private Path directory = Path.of("data", "pluginFiles");
}
