package com.whim.plugin.database;

import com.whim.core.exception.ServiceException;
import com.whim.plugin.config.PluginRuntimeProperties.Database;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.entity.PluginDatabaseAccount;
import com.whim.plugin.runtime.JavaPluginPackage;
import com.whim.plugin.service.impl.PluginDatabaseAccountService;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 同库表归属、按插件独立的 Flyway 迁移历史和显式数据清理。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PluginTableDatabase implements SmartInitializingSingleton {
    private final DataSourceProperties properties;
    private final JdbcTemplate jdbc;
    private final PluginMigrationService migrations;
    private final PluginDatabaseAccountService accounts;

    /**
     * 在单实例宿主接受请求、恢复插件之前，撤销上次异常退出遗留的账号。
     */
    @Override
    public void afterSingletonsInstantiated() {
        // 只处理本库中已经持久登记的临时账号，不能按账号前缀扫描或删除其他 MySQL 用户。
        String key = getDatabaseKey();
        for (PluginDatabaseAccount account : accounts.lambdaQuery().eq(PluginDatabaseAccount::getDatabaseKey, key).list()) {
            revoke(account.getUsername());
        }
    }

    /**
     * 按不含连接参数和凭据的地址区分宿主，避免还原副本时误清理其他库的账号。
     *
     * @return 宿主数据库标识
     */
    private String getDatabaseKey() {
        return DigestUtils.sha256Hex(properties.determineUrl().split("[?]", 2)[0]);
    }

    /**
     * 只撤销宿主生成的精确账号，失败时保留登记供下次启动重试。
     *
     * @param username 待回收的临时账号
     */
    private void revoke(String username) {
        if (!username.matches("wp[a-f0-9]{24}")) {
            log.warn("插件临时账号登记格式错误，已跳过回收");
            return;
        }
        try (Connection connection = jdbc.getDataSource().getConnection(); Statement control = connection.createStatement()) {
            control.execute("DROP USER IF EXISTS '" + username + "'@'%'");
            accounts.deleteAccount(username, getDatabaseKey());
        } catch (SQLException | RuntimeException exception) {
            log.warn("回收插件数据库账号失败，将在下次启动时重试，账号={}，异常类型={}", username, exception.getClass().getName());
        }
    }

    /**
     * 使用原表前缀或由标识生成的稳定前缀，仅执行未完成的迁移。
     *
     * @param archive 已核验的归档
     * @param owner 当前数据所属安装记录
     * @return 不含宿主凭据的表归属描述
     */
    public Database prepare(JavaPluginPackage archive, InstalledPlugin owner) {
        String pluginId = archive.getManifest().get("pluginId").asString();
        String prefix = owner == null ? "wp" + DigestUtils.sha256Hex(pluginId).substring(0, 20) + "_" : owner.getTablePrefix();
        Database database = getDatabase(prefix, owner);
        Map<Integer, String> scripts = migrations.getScripts(archive);
        int previous = migrations.validateHistory(archive, owner, scripts);
        PluginTablePlan plan = new PluginTablePlan(archive, scripts, previous, prefix);
        // 旧安装没有独立的历史表，必须先确认旧表仍在，再按已经逐份核验的脚本版本建立基线。
        if (owner != null) {
            verifyTables(prefix, plan.getPreviousTables());
        }
        if (scripts.keySet().stream().anyMatch(version -> version > previous)) {
            List<JavaMigration> steps = new ArrayList<>();
            scripts.forEach((version, path) -> {
                String hash = DigestUtils.sha256Hex(archive.getResources().get(path));
                List<String> statements = plan.getStatements().get(version);
                if (statements == null || statements.isEmpty()) {
                    throw new IllegalArgumentException("插件迁移脚本不能为空");
                }
                steps.add(new Migration(MigrationVersion.fromVersion(version.toString()), hash, hash.hashCode(), statements));
            });
            // 不扫描宿主迁移目录。DDL 使用独立连接，重试时依赖历史表，严禁自动修复失败记录。
            Flyway.configure().dataSource(jdbc.getDataSource()).table(prefix + "whim_history")
                    .locations(new String[0]).javaMigrations(steps.toArray(JavaMigration[]::new))
                    .baselineVersion(MigrationVersion.fromVersion(Integer.toString(previous)))
                    .baselineOnMigrate(true).cleanDisabled(true).lockRetryCount(5).load().migrate();
        }
        verifyTables(prefix, plan.getTables());
        return database;
    }

    /**
     * 根据真实的宿主地址验证表归属，兼容先前分配的随机前缀。
     *
     * @param prefix 宿主登记的前缀
     * @param owner 已持有数据的版本
     * @return 表空间标识信息
     */
    private Database getDatabase(String prefix, InstalledPlugin owner) {
        String url = properties.determineUrl();
        if (prefix == null || !prefix.matches("wp[a-f0-9]{20}_") || !url.startsWith("jdbc:mysql://")) {
            throw new ServiceException("原数据未登记同库前缀，请核对独立库配置");
        }
        URI location = URI.create(url.substring(5));
        Database database = new Database();
        database.setHost(location.getHost());
        database.setPort(location.getPort() == -1 ? 3306 : location.getPort());
        database.setSchema(location.getPath().substring(1));
        database.setTablePrefix(prefix);
        if (owner != null && !migrations.getIdentity(database).equals(owner.getDatabaseIdentity())) {
            throw new ServiceException("宿主数据库或插件表归属已变化，已取消操作");
        }
        return database;
    }

    /**
     * 只核对本次迁移声明的确切业务表，拒绝用空表代替缺失的旧数据。
     *
     * @param prefix 已校验的物理前缀
     * @param names 已解析的逻辑表名
     */
    private void verifyTables(String prefix, java.util.Set<String> names) {
        if (names.isEmpty()) {
            return;
        }
        // 元数据查询一次核对整组表；前缀和名称均由迁移编译器验证过字符集。
        String tables = names.stream().map(name -> "'" + prefix + name + "'").collect(Collectors.joining(","));
        try (Connection connection = jdbc.getDataSource().getConnection(); Statement query = connection.createStatement()) {
            query.setQueryTimeout(10);
            try (java.sql.ResultSet rows = query.executeQuery("SELECT COUNT(*) FROM information_schema.tables "
                    + "WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE' AND table_name IN (" + tables + ")")) {
                if (!rows.next() || rows.getInt(1) != names.size()) {
                    throw new ServiceException("插件业务表不完整，请核对原库和迁移历史");
                }
            }
        } catch (SQLException exception) {
            throw new ServiceException("核对插件表失败", exception);
        }
    }

    /**
     * 仅在明确永久删除后按逆序移除本插件业务表和迁移历史。
     *
     * @param archive 已复核的原安装包
     * @param owner 已标记清理的逻辑删除记录
     */
    public void deleteBusinessTables(JavaPluginPackage archive, InstalledPlugin owner) {
        if (!owner.ownsBusinessTables() || !"purging".equals(owner.getDataState())
                || !owner.getSha256().equals(archive.getDigest())
                || !owner.getPluginId().equals(archive.getManifest().get("pluginId").asString())) {
            throw new ServiceException("插件清理记录与归档不一致");
        }
        String prefix = owner.getTablePrefix();
        getDatabase(prefix, owner);
        Map<Integer, String> scripts = migrations.getScripts(archive);
        PluginTablePlan plan = new PluginTablePlan(archive, scripts, migrations.validateHistory(archive, owner, scripts), prefix);
        try (Connection connection = jdbc.getDataSource().getConnection(); Statement statement = connection.createStatement()) {
            String names = new ArrayList<>(plan.getTables()).reversed().stream()
                    .map(name -> "`" + prefix + name + "`").collect(Collectors.joining(", "));
            statement.setQueryTimeout(15);
            statement.execute("DROP TABLE IF EXISTS " + names + ", `" + prefix + "whim_history`");
        } catch (SQLException exception) {
            throw new ServiceException("清理业务表失败，请检查删除权限及外键依赖", exception);
        }
    }

    /**
     * @author Jince
     * @date 2026/12/23
     * @description 一份已编译并绑定表前缀的版本脚本，描述保存原始文件的完整摘要。
     */
    @Getter
    @RequiredArgsConstructor
    private static final class Migration implements JavaMigration {
        private final MigrationVersion version;
        private final String description;
        private final Integer checksum;
        private final List<String> statements;

        /**
         * MySQL 结构变更会隐式提交，失败必须保留迁移状态。
         *
         * @return 不支持事务内执行
         */
        @Override
        public boolean canExecuteInTransaction() {
            return false;
        }

        /**
         * 顺序执行本版本的迁移语句。
         *
         * @param context 插件历史表对应的 Flyway 连接上下文
         * @throws SQLException 数据库拒绝迁移
         */
        @Override
        public void migrate(Context context) throws SQLException {
            try (Statement statement = context.getConnection().createStatement()) {
                statement.setQueryTimeout(30);
                for (String sql : statements) {
                    statement.execute(sql);
                }
            }
        }
    }
}
