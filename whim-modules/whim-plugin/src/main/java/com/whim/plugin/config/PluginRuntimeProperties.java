package com.whim.plugin.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;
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
    /** 保留已有独立库和命令行配置。在线服务权限由管理员按安装版本确认。 */
    private Map<String, JavaGrant> javaGrants = Map.of();
    /** 可选的原有独立库配置目录。 */
    private String grantDirectory;
    private String adminOrigin;
    private String siteOrigin;
    private String siteBind = "127.0.0.1";
    private int sitePort = 8090;

    /**
     * @author Jince
     * @date 2026/12/22
     * @description 由部署方持有的插件服务授权，插件归档不能指定连接目标。
     */
    @Getter
    @Setter
    public static class JavaGrant {
        private Set<String> services = Set.of();
        private Database database;
        /** 仅宿主迁移器使用的独立账号，不能传入子进程。 */
        private String migrationUsername;
        private String migrationPassword;
    }

    /**
     * @author Jince
     * @date 2026/12/22
     * @description 插件专用的有限权限账号，不包含宿主管理凭据。
     */
    @Getter
    @Setter
    public static class Database {
        private String host;
        private int port = 3306;
        private String schema;
        private String tablePrefix;
        private String sslMode = "VERIFY_IDENTITY";
        private String username;
        private String password;
    }
}
