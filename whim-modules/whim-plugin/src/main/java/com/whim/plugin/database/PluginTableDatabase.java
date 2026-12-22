package com.whim.plugin.database;

import com.whim.core.exception.ServiceException;
import com.whim.core.utils.IdUtils;
import com.whim.core.utils.RandomStringUtils;
import com.whim.plugin.config.PluginRuntimeProperties.Database;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.entity.PluginDatabaseAccount;
import com.whim.plugin.runtime.JavaPluginPackage;
import com.whim.plugin.service.impl.PluginDatabaseAccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 在宿主库按物理表授权。建表、旧数据读取和运行各自使用独立的短期账号。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PluginTableDatabase implements SmartInitializingSingleton {
    private static final String READ = "SELECT";
    private static final String WRITE = "SELECT, INSERT, UPDATE, DELETE";
    private static final String MIGRATE = WRITE + ", CREATE, ALTER, INDEX, REFERENCES";
    private final DataSourceProperties dataSource;
    private final PluginMigrationService migrations;
    private final PluginDatabaseAccountService accounts;

    /**
     * 在单实例宿主接受请求、恢复进程之前，撤销上次异常退出遗留的账号。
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
        return DigestUtils.sha256Hex(dataSource.determineUrl().split("[?]", 2)[0]);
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
        try (Connection connection = administrator(); Statement control = connection.createStatement()) {
            control.execute("DROP USER IF EXISTS '" + username + "'@'%'");
            accounts.deleteAccount(username, getDatabaseKey());
        } catch (SQLException | RuntimeException exception) {
            log.warn("回收插件数据库账号失败，将在下次启动时重试，账号={}，异常类型={}", username, exception.getClass().getName());
        }
    }

    /**
     * 准备当前版本业务表，再签发仅有表级读写权的运行账号。
     *
     * @param archive 已核验的归档
     * @param owner 当前数据所属安装记录
     * @return 交给插件进程管理的账号
     */
    public Account prepare(JavaPluginPackage archive, InstalledPlugin owner) {
        if (owner != null && owner.getTablePrefix() == null) {
            throw new IllegalArgumentException("原版本使用独立库，请保留原库配置，不能自动切换为空表");
        }
        Map<Integer, String> scripts = migrations.getScripts(archive);
        int lastVersion = migrations.validateHistory(archive, owner, scripts);
        // 重装时历史脚本已逐份验摘要。没有新增迁移即可复用原表，避免仅更新页面也复制整库数据。
        boolean resume = owner != null && (owner.getSha256().equals(archive.getDigest())
                || "retained".equals(owner.getDataState()) && scripts.keySet().stream().noneMatch(version -> version > lastVersion));
        String prefix = resume ? owner.getTablePrefix() : "wp" + IdUtils.uuid32().substring(0, 20) + "_";
        PluginTablePlan plan = new PluginTablePlan(archive, scripts, lastVersion, prefix);
        try {
            if (!resume) {
                migrate(plan, prefix, owner);
            }
            Account account = issue(prefix, plan.getTables(), WRITE, resume ? owner : null);
            boolean ready = false;
            try (Connection connection = account.connect()) {
                account.verifyTables(connection);
                ready = true;
                return account;
            } finally {
                if (!ready) {
                    account.close();
                }
            }
        } catch (SQLException exception) {
            // 禁止将 JDBC 错误中的 SQL、账号或口令返回给请求方。
            log.warn("插件业务表准备失败，摘要={}，表前缀={}，数据库错误码={}", archive.getDigest(), prefix, exception.getErrorCode());
            throw new ServiceException("插件业务表准备失败，请检查 MySQL 加密连接、迁移语法和表级授权，原有数据未改动");
        }
    }

    /**
     * 删除已确认卸载版本的确切业务表，禁止通过前缀扫描或运行插件提供的删除语句。
     *
     * @param archive 按原安装摘要重新验证的归档
     * @param owner 已锁定的待清理数据归属
     */
    public void deleteBusinessTables(JavaPluginPackage archive, InstalledPlugin owner) {
        if (!owner.ownsBusinessTables() || !"purging".equals(owner.getDataState())
                || !owner.getSha256().equals(archive.getDigest())
                || !owner.getPluginId().equals(archive.getManifest().get("pluginId").asString())) {
            throw new ServiceException("插件清理记录与归档不一致");
        }
        String prefix = owner.getTablePrefix();
        Map<Integer, String> scripts = migrations.getScripts(archive);
        PluginTablePlan plan = new PluginTablePlan(archive, scripts, migrations.validateHistory(archive, owner, scripts), prefix);
        // 只给临时账号逐表授权。CREATE 允许在重试时对已不存在的表申请权限，连接不交给插件。
        try (Account cleanup = issue(prefix, plan.getTables(), "CREATE, DROP", owner);
             Connection connection = cleanup.connect(); Statement statement = connection.createStatement()) {
            // 迁移只允许外键引用先前声明的表，反向删除可先解除子表引用。
            String names = new ArrayList<>(plan.getTables()).reversed().stream()
                    .map(name -> "`" + prefix + name + "`").collect(Collectors.joining(", "));
            statement.setQueryTimeout(15);
            statement.execute("DROP TABLE IF EXISTS " + names);
        } catch (SQLException exception) {
            log.warn("清理插件业务表失败，插件={}，数据库错误码={}", owner.getPluginId(), exception.getErrorCode());
            throw new ServiceException("清理业务表失败，请检查表级权限及外键依赖");
        }
    }

    /**
     * 在随机新前缀下重建历史表，旧表只通过独立只读连接复制。
     *
     * @param plan 已编译的迁移
     * @param prefix 新版本表前缀
     * @param owner 旧数据归属
     * @throws SQLException 数据库拒绝迁移或复制
     */
    private void migrate(PluginTablePlan plan, String prefix, InstalledPlugin owner) throws SQLException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        try (Account migration = issue(prefix, plan.getTables(), MIGRATE, null);
             Connection destination = migration.connect()) {
            if (!migrations.getTables(destination).isEmpty()) {
                throw new ServiceException("插件候选表已存在，已取消迁移");
            }
            execute(destination, plan.getHistory(), deadline);
            if (owner != null) {
                try (Account source = issue(owner.getTablePrefix(), plan.getPreviousTables(), READ, owner);
                     Connection original = source.connect()) {
                    source.verifyTables(original);
                    original.setReadOnly(true);
                    original.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
                    original.setAutoCommit(false);
                    migrations.copyTables(original, destination, deadline, owner.getTablePrefix(), prefix);
                }
            }
            execute(destination, plan.getAdditions(), deadline);
            migration.verifyTables(destination);
        }
    }

    /**
     * 迁移只能在专用受限连接上逐条执行，不把插件 SQL 交给应用连接。
     *
     * @param connection 迁移连接
     * @param scripts 带物理表名的 SQL
     * @param deadline 迁移截止时间
     * @throws SQLException 迁移失败
     */
    private void execute(Connection connection, List<String> scripts, long deadline) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : scripts) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    throw new ServiceException("插件表迁移超时，已取消升级");
                }
                statement.setQueryTimeout((int) TimeUnit.NANOSECONDS.toSeconds(remaining) + 1);
                statement.execute(sql);
            }
        }
    }

    /**
     * MySQL 账号管理会隐式提交，使用独立物理连接，避免提交当前安装事务。
     *
     * @return 仅用于账号管理的连接
     * @throws SQLException 无法连接宿主库
     */
    private Connection administrator() throws SQLException {
        return DriverManager.getConnection(dataSource.determineUrl(), dataSource.determineUsername(), dataSource.determinePassword());
    }

    /**
     * 只向新账号授予经过校验的具体表，不授予库级权限。
     *
     * @param prefix 本次授权的表前缀
     * @param names 经迁移计划验证的逻辑表名
     * @param rights 当前阶段的权限
     * @param owner 如有原数据，必须先核对归属
     * @return 专属临时账号
     */
    private Account issue(String prefix, Set<String> names, String rights, InstalledPlugin owner) {
        String url = dataSource.determineUrl();
        if (!url.startsWith("jdbc:mysql://") || !prefix.matches("wp[a-f0-9]{20}_") || names.isEmpty()) {
            throw new IllegalArgumentException("请检查宿主 MySQL 连接和插件表归属");
        }
        URI location = URI.create(url.substring(5));
        Account account = new Account();
        account.setHost(location.getHost());
        account.setPort(location.getPort() == -1 ? 3306 : location.getPort());
        account.setSchema(location.getPath().substring(1));
        account.setTablePrefix(prefix);
        account.setUsername("wp" + IdUtils.uuid32().substring(0, 24));
        account.setPassword(RandomStringUtils.random(36) + "Aa7!");
        if (location.getQuery() != null && Arrays.stream(location.getQuery().split("&")).anyMatch("sslMode=REQUIRED"::equalsIgnoreCase)) {
            account.setSslMode("REQUIRED");
        }
        String identity = migrations.getIdentity(account);
        if (owner != null && !identity.equals(owner.getDatabaseIdentity())) {
            throw new IllegalArgumentException("当前插件业务表与登记的数据库或表前缀不一致");
        }
        account.tables = names.stream().map(name -> prefix + name).collect(Collectors.toUnmodifiableSet());
        account.privileges = Set.of(rights.split(", "));
        String principal = "'" + account.getUsername() + "'@'%'";
        boolean issued = false;
        try (Connection connection = administrator(); Statement control = connection.createStatement()) {
            // 受信连接只接收宿主生成的账号和严格限定的标识符，不能执行包内的 SQL。
            control.execute("CREATE USER " + principal + " IDENTIFIED BY '" + account.getPassword() + "' REQUIRE SSL");
            account.active = true;
            // 账号 DDL 无法随启用事务回滚。登记独立提交后才准许赋予业务表权限。
            accounts.addAccount(account.getUsername(), getDatabaseKey());
            for (String table : account.tables) {
                control.execute("GRANT " + rights + " ON `" + account.getSchema() + "`.`" + table + "` TO " + principal);
            }
            issued = true;
            return account;
        } catch (SQLException exception) {
            log.warn("签发插件表级账号失败，数据库错误码={}", exception.getErrorCode());
            throw new ServiceException("无法分配插件专属表，请检查宿主 MySQL 账号是否有 CREATE USER 和对应表的授权权限");
        } finally {
            if (!issued) {
                account.close();
            }
        }
    }

    /**
     * @author Jince
     * @date 2026/12/22
     * @description 随受限连接或运行进程一起回收的表级账号，只有连接参数会下发到运行器。
     */
    public final class Account extends Database implements AutoCloseable {
        private Set<String> tables;
        private Set<String> privileges;
        private boolean active;

        /**
         * 核验实际生效的授权，拒绝额外角色、全局权限、库级权限和可转授权限。
         *
         * @return 已校验的受限连接
         * @throws SQLException 连接或授权核验失败
         */
        private Connection connect() throws SQLException {
            String url = "jdbc:mysql://" + getHost() + ":" + getPort() + "/" + getSchema() + "?sslMode=" + getSslMode()
                    + "&connectTimeout=5000&socketTimeout=15000&allowMultiQueries=false&allowLoadLocalInfile=false"
                    + "&useCursorFetch=true&useServerPrepStmts=true&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true";
            Connection connection = DriverManager.getConnection(url, getUsername(), getPassword());
            boolean verified = false;
            try (Statement statement = connection.createStatement();
                 ResultSet grants = statement.executeQuery("SHOW GRANTS FOR CURRENT_USER")) {
                Set<String> pending = new HashSet<>(tables);
                while (grants.next()) {
                    String grant = grants.getString(1);
                    if (grant.startsWith("GRANT USAGE ON *.* TO ") && !grant.contains("WITH GRANT OPTION")) {
                        continue;
                    }
                    String scope = " ON `" + getSchema() + "`.`";
                    int start = grant.indexOf(scope);
                    int end = grant.indexOf("` TO ");
                    if (!grant.startsWith("GRANT ") || start <= 6 || end <= start + scope.length()
                            || grant.contains("WITH GRANT OPTION") || !pending.remove(grant.substring(start + scope.length(), end))
                            || !privileges.equals(Set.of(grant.substring(6, start).split(", ")))) {
                        throw new ServiceException("插件账号包含未授权的数据库权限，已拒绝运行");
                    }
                }
                if (!pending.isEmpty()) {
                    throw new ServiceException("插件账号缺少已声明业务表的权限");
                }
                verified = true;
                return connection;
            } finally {
                if (!verified) {
                    connection.close();
                }
            }
        }

        /**
         * 核对当前可见的全部业务表与归档声明一致。
         *
         * @param connection 已验证的受限连接
         * @throws SQLException 读取元数据失败
         */
        private void verifyTables(Connection connection) throws SQLException {
            if (!tables.equals(Set.copyOf(migrations.getTables(connection)))) {
                throw new ServiceException("插件实际业务表与登记的迁移脚本不一致，已停止启用");
            }
        }

        /**
         * 正常停止、启动失败或切换回滚时回收当前账号，保留业务数据。
         */
        @Override
        public synchronized void close() {
            if (active) {
                revoke(getUsername());
                active = false;
            }
        }
    }
}
