package com.whim.plugin.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 插件市场仓库、运行器命令和私有附件目录。
 */
@Getter
@Setter
@ConfigurationProperties("whim.plugin")
public class PluginRuntimeProperties {
    private String marketRepository;
    private Path directory = Path.of("data", "pluginFiles");
    /** 可选的运行镜像摘要，留空时由宿主定位并锁定本地 API 3 公共镜像。 */
    private String workerImage;
}
