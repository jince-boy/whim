package com.whim.snailjob.server;

import cn.hutool.crypto.SecureUtil;
import com.whim.core.auth.InitialPasswordFile;
import com.whim.core.utils.RandomStringUtils;
import lombok.AccessLevel;
import lombok.Setter;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.callback.BaseCallback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.util.Assert;

import java.nio.file.Path;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 为调度库首次迁移提供管理账号和分环境执行器凭据。
 */
@Setter
@ConfigurationProperties("whim.snailjob")
public class SnailJobInitialization extends BaseCallback implements FlywayConfigurationCustomizer {
    private static final MigrationVersion INITIAL_VERSION = MigrationVersion.fromVersion("37");

    private Path initialPasswordFile;
    private String devToken;
    private String prodToken;

    @Setter(AccessLevel.NONE)
    private String generatedPassword;

    /**
     * 按 SnailJob 登录协议生成初始密码摘要，并限定可写入迁移脚本的令牌字符。
     *
     * @param configuration 调度库 Flyway 配置
     */
    @Override
    public void customize(FluentConfiguration configuration) {
        Assert.notNull(initialPasswordFile, "请配置调度中心的初始密码文件路径");
        Assert.isTrue(devToken.matches("[a-zA-Z0-9_-]{24,64}") && prodToken.matches("[a-zA-Z0-9_-]{24,64}"),
                "执行器令牌应由 24 至 64 位字母、数字、下划线或连字符组成");
        Assert.isTrue(!devToken.equals(prodToken), "开发与生产执行器必须使用不同的令牌");
        // Flyway 解析 SQL 前需要密码摘要，只有真正执行初始化迁移时才写入明文文件。
        generatedPassword = RandomStringUtils.randomAlphaNumeric(32);
        configuration.placeholders(Map.of(
                "adminPasswordHash", SecureUtil.sha256(SecureUtil.md5(generatedPassword)),
                "devToken", devToken,
                "prodToken", prodToken));
    }

    /**
     * 在存在待处理的初始密码时监听单次迁移和迁移结束事件。
     *
     * @param event Flyway 事件
     * @param context 迁移上下文
     * @return 是否处理当前事件
     */
    @Override
    public boolean supports(Event event, Context context) {
        return generatedPassword != null && (event == Event.BEFORE_EACH_MIGRATE || event == Event.AFTER_MIGRATE);
    }

    /**
     * 在初始化脚本执行前保存首次登录密码，已有库重启或升级时不生成凭据文件。
     *
     * @param event Flyway 事件
     * @param context 迁移上下文
     */
    @Override
    public void handle(Event event, Context context) {
        if (event == Event.AFTER_MIGRATE) {
            generatedPassword = null;
        } else if (INITIAL_VERSION.equals(context.getMigrationInfo().getVersion())) {
            // 文件不可写时必须先中止，避免在库中创建无法登录的管理员。
            InitialPasswordFile.writeInitialPassword(initialPasswordFile, generatedPassword);
            generatedPassword = null;
        }
    }
}
