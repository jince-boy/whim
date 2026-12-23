package com.whim.plugin.database;

import com.whim.core.exception.ServiceException;
import com.whim.plugin.config.PluginRuntimeProperties.Database;
import com.whim.plugin.config.PluginRuntimeProperties.JavaGrant;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.runtime.JavaPluginPackage;
import com.whim.plugin.runtime.PluginReleasePolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 在独立空库重建已批准的历史结构并复制数据，迁移失败不改原库。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginMigrationService {
    private final PluginReleasePolicy policy;
    private final JsonMapper mapper;

    /**
     * 绑定部署方配置的物理库，禁止授权文件变更时悄悄换库。
     *
     * @param database 版本独立库
     * @return 不包含口令的数据库标识
     */
    public String getIdentity(Database database) {
        if (database == null || database.getHost() == null || !database.getHost().matches("[a-zA-Z0-9.-]{1,253}")
                || database.getPort() < 1 || database.getPort() > 65535 || database.getSchema() == null
                || !database.getSchema().matches("[a-zA-Z][a-zA-Z0-9_]{0,63}")
                || Set.of("mysql", "sys", "information_schema", "performance_schema").contains(database.getSchema().toLowerCase(Locale.ROOT))
                || database.getTablePrefix() == null && (database.getUsername() == null || database.getPassword() == null)) {
            throw new IllegalArgumentException("请检查独立数据库配置");
        }
        String namespace = database.getTablePrefix() == null ? "" : "/" + database.getTablePrefix();
        return DigestUtils.sha256Hex((database.getHost() + ":" + database.getPort() + "/" + database.getSchema() + namespace)
                .toLowerCase(Locale.ROOT));
    }

    /**
     * 仅连接受信配置中的独立 MySQL，事务与宿主系统数据源分离。
     *
     * @param database 插件库地址
     * @param username 当前阶段的专用账号
     * @param password 专用账号口令
     * @return 已验证服务端身份的连接
     * @throws SQLException 无法连接插件库
     */
    private Connection connect(Database database, String username, String password) throws SQLException {
        String url = "jdbc:mysql://" + database.getHost() + ":" + database.getPort() + "/" + database.getSchema()
                + "?sslMode=VERIFY_IDENTITY&connectTimeout=5000&socketTimeout=15000&allowMultiQueries=false"
                + "&allowLoadLocalInfile=false&useCursorFetch=true&useServerPrepStmts=true&connectionTimeZone=UTC"
                + "&forceConnectionTimeZoneToSession=true";
        Connection connection = DriverManager.getConnection(url, username, password);
        boolean checked = false;
        try (Statement query = connection.createStatement();
             ResultSet grants = query.executeQuery("SHOW GRANTS FOR CURRENT_USER")) {
            boolean runtime = database.getUsername().equals(username);
            Set<String> allowed = runtime ? Set.of("SELECT", "INSERT", "UPDATE", "DELETE")
                    : Set.of("SELECT", "INSERT", "UPDATE", "DELETE", "CREATE", "ALTER", "DROP", "INDEX", "REFERENCES");
            // 拒绝全局权限、角色继承和跨库授权，迁移脚本不能借高权限账号访问系统库。
            while (grants.next()) {
                String statement = grants.getString(1);
                if (statement.startsWith("GRANT USAGE ON *.* TO ")) {
                    continue;
                }
                int boundary = statement.indexOf(" ON ");
                String schema = database.getSchema().replace("_", "\\_");
                String scope = " ON `" + schema + "`.* TO ";
                if (!statement.startsWith("GRANT ") || boundary <= 6 || statement.contains("WITH GRANT OPTION")
                        || !statement.startsWith(scope, boundary)
                        || !allowed.containsAll(List.of(statement.substring(6, boundary).split(", ")))) {
                    throw new IllegalArgumentException("插件数据库账号必须仅持有当前独立库的必要权限，库名下划线请转义");
                }
            }
            checked = true;
            return connection;
        } finally {
            if (!checked) {
                connection.close();
            }
        }
    }

    /**
     * 对归档中的迁移按数字版本排序，禁止同版本脚本覆盖。
     *
     * @param archive 已验证的安装包
     * @return 按版本排序的脚本路径
     */
    Map<Integer, String> getScripts(JavaPluginPackage archive) {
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
    int validateHistory(JavaPluginPackage archive, InstalledPlugin owner, Map<Integer, String> scripts) {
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
     * 仅在首次接管独立库或更换版本时准备候选库。
     *
     * @param archive 已核验归档
     * @param grant 当前资源授权
     * @param owner 保留业务数据的原安装记录
     * @return 候选数据库身份，无数据库时为空
     */
    public String prepare(JavaPluginPackage archive, JavaGrant grant, InstalledPlugin owner) {
        Database target = grant.getDatabase();
        if (target == null) {
            if (owner != null) {
                throw new IllegalArgumentException("已有插件业务数据，不能在升级时取消数据库授权");
            }
            return null;
        }
        String identity = getIdentity(target);
        // 独立进行账号权限核验，不向插件传递部署账号。
        try (Connection runtime = connect(target, target.getUsername(), target.getPassword())) {
            if (!runtime.isValid(3)) {
                throw new IllegalArgumentException("插件业务库连接不可用");
            }
        } catch (SQLException exception) {
            throw new IllegalArgumentException("无法核验插件业务库账号，请检查主机、TLS 和独立库权限");
        }
        if (owner != null && owner.getSha256().equals(archive.getDigest())) {
            if (!identity.equals(owner.getDatabaseIdentity())) {
                throw new IllegalArgumentException("在用版本的独立库地址发生变化");
            }
            return identity;
        }
        if (owner != null && identity.equals(owner.getDatabaseIdentity())) {
            throw new IllegalArgumentException("升级必须提供独立空白候选库，原库保留用于失败恢复");
        }
        Map<Integer, String> scripts = getScripts(archive);
        if (scripts.isEmpty() && owner == null) {
            return identity;
        }
        if (grant.getMigrationUsername() == null || grant.getMigrationPassword() == null
                || grant.getMigrationUsername().equals(target.getUsername())) {
            throw new IllegalArgumentException("请配置只对候选库有权限的独立迁移账号");
        }
        int lastVersion = validateHistory(archive, owner, scripts);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        try (Connection destination = connect(target, grant.getMigrationUsername(), grant.getMigrationPassword())) {
            if (!getTables(destination).isEmpty()) {
                throw new IllegalArgumentException("候选库必须为空，失败残留请核对后更换新库");
            }
            // 历史脚本有独立摘要校验，只在候选库重放。业务数据复制后才执行增量迁移。
            for (Map.Entry<Integer, String> script : scripts.entrySet()) {
                if (script.getKey() <= lastVersion) {
                    migrate(destination, archive.getResources().get(script.getValue()), deadline);
                }
            }
            if (owner != null) {
                Database source = policy.getGrant(owner.getSha256(), Set.of("plugin.database")).getDatabase();
                if (!getIdentity(source).equals(owner.getDatabaseIdentity())) {
                    throw new IllegalArgumentException("原版本业务库配置与登记信息不一致");
                }
                try (Connection original = connect(source, source.getUsername(), source.getPassword())) {
                    original.setReadOnly(true);
                    original.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
                    original.setAutoCommit(false);
                    copyTables(original, destination, deadline, "", "");
                }
            }
            for (Map.Entry<Integer, String> script : scripts.entrySet()) {
                if (script.getKey() > lastVersion) {
                    migrate(destination, archive.getResources().get(script.getValue()), deadline);
                }
            }
            log.info("插件候选库迁移完成，摘要={}，迁移数量={}", archive.getDigest(), scripts.size());
            return identity;
        } catch (SQLException | org.springframework.jdbc.datasource.init.ScriptException exception) {
            // SQL、地址和数据库口令不得作为后台提示返回。
            log.warn("插件候选库准备失败，摘要={}，异常类型={}", archive.getDigest(), exception.getClass().getName());
            throw new ServiceException("插件候选库准备失败，请检查数据库权限、迁移脚本与连接状态，原库未改动");
        }
    }

    /**
     * 迁移账号只在当前专用连接上执行经逐包批准的 SQL。
     *
     * @param destination 候选库连接
     * @param script 迁移内容
     * @param deadline 总截止时间
     */
    private void migrate(Connection destination, byte[] script, long deadline) {
        if (System.nanoTime() >= deadline) {
            throw new ServiceException("插件迁移超过允许的暂停时间");
        }
        ScriptUtils.executeSqlScript(destination, new EncodedResource(new ByteArrayResource(script), StandardCharsets.UTF_8));
    }

    /**
     * 仅处理能由插件历史迁移重建的普通表，限定账号看到的表必须全部属于当前插件。
     *
     * @param connection 插件库连接
     * @return 业务表名
     * @throws SQLException 元数据不可读
     */
    List<String> getTables(Connection connection) throws SQLException {
        List<String> names = new ArrayList<>();
        try (Statement query = connection.createStatement();
             ResultSet tables = query.executeQuery("SHOW FULL TABLES")) {
            while (tables.next()) {
                String name = tables.getString(1);
                if (!"BASE TABLE".equals(tables.getString(2)) || !name.matches("[a-zA-Z0-9_]{1,64}")) {
                    throw new IllegalArgumentException("自动复制仅支持普通业务表");
                }
                names.add(name);
            }
        }
        return names.stream().sorted().toList();
    }

    /**
     * 按批复制一致性快照，候选表先清除重放脚本产生的初始数据，失败时保留原表。
     *
     * @param source 原库只读事务
     * @param destination 尚未开放的候选库
     * @param deadline 迁移截止时间
     * @param sourcePrefix 原表前缀，独立库为空字符串
     * @param targetPrefix 候选表前缀，独立库为空字符串
     * @throws SQLException 批量复制失败
     */
    void copyTables(Connection source, Connection destination, long deadline, String sourcePrefix, String targetPrefix)
            throws SQLException {
        List<String> tables = getTables(source);
        if (tables.stream().anyMatch(table -> !table.startsWith(sourcePrefix))
                || !tables.stream().map(table -> targetPrefix + table.substring(sourcePrefix.length())).toList()
                .equals(getTables(destination))) {
            throw new IllegalArgumentException("历史迁移无法重建原库表结构，已取消升级");
        }
        destination.setAutoCommit(false);
        try (Statement control = destination.createStatement()) {
            // 引用表可能存在环，整库复制期间仅关闭候选连接的外键顺序校验。
            control.execute("SET FOREIGN_KEY_CHECKS=0");
            for (String table : tables) {
                // 物理表名仅来自已核验的元数据和宿主生成的前缀，复制时不向新版本授予原表权限。
                String target = targetPrefix + table.substring(sourcePrefix.length());
                control.executeUpdate("DELETE FROM `" + target + "`");
                try (PreparedStatement query = source.prepareStatement("SELECT * FROM `" + table + "`")) {
                    query.setFetchSize(128);
                    try (ResultSet rows = query.executeQuery()) {
                        int columns = rows.getMetaData().getColumnCount();
                        List<String> fields = new ArrayList<>();
                        for (int index = 1; index <= columns; index++) {
                            String field = rows.getMetaData().getColumnName(index);
                            if (!field.matches("[a-zA-Z0-9_]{1,64}")) {
                                throw new IllegalArgumentException("自动复制不支持该字段名称");
                            }
                            fields.add("`" + field + "`");
                        }
                        String insert = "INSERT INTO `" + target + "` (" + String.join(",", fields)
                                + ") VALUES (" + String.join(",", java.util.Collections.nCopies(columns, "?")) + ")";
                        try (PreparedStatement write = destination.prepareStatement(insert)) {
                            int count = 0;
                            while (rows.next()) {
                                if (System.nanoTime() >= deadline) {
                                    throw new ServiceException("复制插件业务数据超时，已取消升级");
                                }
                                for (int index = 1; index <= columns; index++) {
                                    write.setObject(index, rows.getObject(index));
                                }
                                write.addBatch();
                                if (++count % 128 == 0) {
                                    write.executeBatch();
                                }
                            }
                            if (count % 128 != 0) {
                                write.executeBatch();
                            }
                        }
                    }
                }
            }
            control.execute("SET FOREIGN_KEY_CHECKS=1");
            destination.commit();
        } finally {
            destination.rollback();
            destination.setAutoCommit(true);
        }
    }
}
