package com.whim.plugin.database;

import com.whim.core.exception.ServiceException;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.runtime.archive.JavaPluginPackage;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.sf.jsqlparser.statement.create.index.CreateIndex;
import org.apache.commons.codec.digest.DigestUtils;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 同库表归属、按插件独立的 Flyway 迁移历史和显式数据清理。
 */
@Service
@RequiredArgsConstructor
public class PluginTableDatabase {
    private final DataSourceProperties properties;
    private final DataSourceTransactionManager hostTransactions;
    private final JsonMapper mapper;

    /**
     * 为已授权的插件创建独立事务管理器，复用宿主连接池和当前线程的事务资源。
     *
     * @return 仅注册到插件子容器的事务管理器
     */
    public JdbcTransactionManager createPluginTransactionManager() {
        return new JdbcTransactionManager(hostTransactions.getDataSource());
    }

    /**
     * 使用原表前缀或由标识生成的稳定前缀，仅执行未完成的迁移。
     *
     * @param archive 已核验的归档
     * @param owner 当前数据所属安装记录
     * @return 本插件已核验的业务表前缀
     */
    public String prepare(JavaPluginPackage archive, InstalledPlugin owner) {
        String pluginId = archive.getManifest().get("pluginId").asString();
        String prefix = owner == null ? "wp" + DigestUtils.sha256Hex(pluginId).substring(0, 20) + "_" : owner.getTablePrefix();
        getDatabaseIdentity(prefix, owner);
        Map<Integer, String> scripts = getScripts(archive);
        int previous = validateHistory(archive, owner, scripts);
        PluginTablePlan plan = new PluginTablePlan(archive, scripts, previous, prefix);
        // 升级和重启均核实已登记的业务表与迁移历史，防止在错误的库中重建基线。
        if (owner != null) {
            Set<String> expected = new HashSet<>(plan.getPreviousTables());
            expected.add("whim_history");
            verifyTables(prefix, expected);
            validateUniqueIndexes(plan);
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
            Flyway.configure().dataSource(hostTransactions.getDataSource()).table(prefix + "whim_history")
                    .locations(new String[0]).javaMigrations(steps.toArray(JavaMigration[]::new))
                    .baselineVersion(MigrationVersion.fromVersion("0"))
                    .baselineOnMigrate(owner == null).cleanDisabled(true).lockRetryCount(5).load().migrate();
        }
        verifyTables(prefix, plan.getTables());
        return prefix;
    }

    /**
     * 在任何新 DDL 之前检查已有数据是否与唯一索引冲突，含空值的组合不参与判重。
     *
     * @param plan 已限定物理表及字段标识的迁移计划
     */
    private void validateUniqueIndexes(PluginTablePlan plan) {
        if (plan.getUniqueIndexes().isEmpty()) {
            return;
        }
        // 插件动态表不对应宿主实体，按已校验的列组合聚合，在迁移使用的独立连接中读取。
        try (Connection connection = hostTransactions.getDataSource().getConnection(); Statement query = connection.createStatement()) {
            query.setQueryTimeout(15);
            for (CreateIndex index : plan.getUniqueIndexes()) {
                List<String> names = index.getIndex().getColumns().stream()
                        .map(column -> "`" + column.getColumnName() + "`").toList();
                String nonNull = names.stream().map(name -> name + " IS NOT NULL").collect(Collectors.joining(" AND "));
                String sql = "SELECT 1 FROM `" + index.getTable().getName() + "` WHERE " + nonNull
                        + " GROUP BY " + String.join(", ", names) + " HAVING COUNT(*) > 1 LIMIT 1";
                try (ResultSet rows = query.executeQuery(sql)) {
                    if (rows.next()) {
                        throw new IllegalArgumentException("插件已有重复数据，无法创建唯一索引，请先核对业务记录");
                    }
                }
            }
        } catch (SQLException exception) {
            throw new ServiceException("预检插件唯一索引失败，请确认字段已存在且数据库可用", exception);
        }
    }

    /**
     * 对归档中的迁移按数字版本排序，禁止同版本脚本覆盖。
     *
     * @param archive 已验证的安装包
     * @return 按版本排序的脚本路径
     */
    private Map<Integer, String> getScripts(JavaPluginPackage archive) {
        Map<Integer, String> scripts = new TreeMap<>();
        archive.getResources().keySet().stream().filter(name -> name.startsWith("database/")).forEach(name -> {
            int version = Integer.parseInt(name.substring(name.lastIndexOf('/') + 2, name.indexOf("__")));
            if (scripts.put(version, name) != null) {
                throw new IllegalArgumentException("插件数据库迁移版本重复");
            }
        });
        return scripts;
    }

    /**
     * 校验历史脚本与已接管的数据版本一致，只允许追加新的迁移。
     *
     * @param archive 已验证的安装包
     * @param owner 现有数据归属
     * @param scripts 按版本排序的脚本路径
     * @return 已执行的最高版本
     */
    private int validateHistory(JavaPluginPackage archive, InstalledPlugin owner, Map<Integer, String> scripts) {
        JsonNode history = owner == null ? mapper.createObjectNode() : mapper.readTree(owner.getManifest()).path("migrations");
        int lastVersion = 0;
        for (Map.Entry<String, JsonNode> item : history.properties()) {
            String file = item.getKey();
            byte[] sql = archive.getResources().get("database/migration/" + file);
            if (sql == null || !DigestUtils.sha256Hex(sql).equals(item.getValue().asString())) {
                throw new IllegalArgumentException("历史迁移缺失或被修改，请仅追加更高版本");
            }
            lastVersion = Math.max(lastVersion, Integer.parseInt(file.substring(1, file.indexOf("__"))));
        }
        for (Map.Entry<Integer, String> script : scripts.entrySet()) {
            if (script.getKey() <= lastVersion && !history.has(script.getValue().substring(script.getValue().lastIndexOf('/') + 1))) {
                throw new IllegalArgumentException("不允许在已执行的迁移版本之间插入脚本");
            }
        }
        return lastVersion;
    }

    /**
     * 将宿主地址、库名和表前缀绑定到安装记录，切换和清理前核对实际归属。
     *
     * @param prefix 本插件的物理表前缀
     * @param owner 已有业务数据的归属版本，首装为空
     * @return 不含凭据的数据库标识
     */
    public String getDatabaseIdentity(String prefix, InstalledPlugin owner) {
        String url = properties.determineUrl();
        if (prefix == null || !prefix.matches("wp[a-f0-9]{20}_") || !url.startsWith("jdbc:mysql://")) {
            throw new ServiceException("请核对宿主数据库与插件表前缀");
        }
        URI location = URI.create(url.substring(5));
        int port = location.getPort() == -1 ? 3306 : location.getPort();
        String schema = location.getPath().substring(1);
        if (location.getHost() == null || port < 1 || port > 65535 || !schema.matches("[a-zA-Z][a-zA-Z0-9_]{0,63}")
                || Set.of("mysql", "sys", "information_schema", "performance_schema").contains(schema.toLowerCase(Locale.ROOT))) {
            throw new ServiceException("请核对宿主数据库地址和业务库名");
        }
        String identity = DigestUtils.sha256Hex((location.getHost() + ":" + port + "/" + schema + "/" + prefix)
                .toLowerCase(Locale.ROOT));
        if (owner != null && !identity.equals(owner.getDatabaseIdentity())) {
            throw new ServiceException("宿主数据库或插件表归属已变化，已取消操作");
        }
        return identity;
    }

    /**
     * 只核对本次迁移声明的确切业务表，拒绝用空表代替缺失的旧数据。
     *
     * @param prefix 已校验的物理前缀
     * @param names 已解析的逻辑表名
     */
    private void verifyTables(String prefix, Set<String> names) {
        if (names.isEmpty()) {
            return;
        }
        // 元数据查询一次核对整组表；前缀和名称均由迁移编译器验证过字符集。
        String tables = names.stream().map(name -> "'" + prefix + name + "'").collect(Collectors.joining(","));
        try (Connection connection = hostTransactions.getDataSource().getConnection(); Statement query = connection.createStatement()) {
            query.setQueryTimeout(10);
            try (ResultSet rows = query.executeQuery("SELECT COUNT(*) FROM information_schema.tables "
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
        getDatabaseIdentity(prefix, owner);
        Map<Integer, String> scripts = getScripts(archive);
        PluginTablePlan plan = new PluginTablePlan(archive, scripts, validateHistory(archive, owner, scripts), prefix);
        try (Connection connection = hostTransactions.getDataSource().getConnection(); Statement statement = connection.createStatement()) {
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
