package com.whim.system.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 系统菜单只读取插件总开关，无需依赖插件运行时。
 */
@Getter
@Setter
@ConfigurationProperties("whim.plugin")
public class PluginMenuProperties {
    private boolean enabled = true;
}
