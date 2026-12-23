package com.whim.plugin.runtime;

import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 限定本机开发宿主中唯一允许连接 Vite 和 IDE 的作者工程。
 */
@Service
@Profile("dev & pluginLocal & !prod")
public final class PluginDevelopment {
    private final String digest;

    /**
     * 校验开发宿主监听范围，调试信任只能由开发者在启动 JVM 时显式授予。
     *
     * @param environment 宿主启动配置
     */
    public PluginDevelopment(Environment environment) {
        digest = System.getProperty("whim.development.trustedDigest", "");
        if (!digest.matches("[a-f0-9]{64}") || !"127.0.0.1".equals(environment.getProperty("server.address"))
                || !"http://localhost:5173".equals(System.getProperty("whim.development.adminOrigin"))) {
            throw new IllegalArgumentException("开发模式仅允许回环监听、指定本机管理端和一个已确认的本地工程摘要");
        }
    }

    /**
     * 判断是否为开发者已核对的本地构建。
     *
     * @param candidate 宿主复算的归档摘要
     * @return 是否允许本地前端联调
     */
    public boolean matches(String candidate) {
        return digest.equals(candidate);
    }
}
