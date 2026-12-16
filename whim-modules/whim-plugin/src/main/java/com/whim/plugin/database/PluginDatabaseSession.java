package com.whim.plugin.database;

import com.whim.core.auth.model.UserInfo;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.mybatisplus.permission.OperationScope;
import com.whim.plugin.support.PluginAttachmentStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 一次调用的受控数据库会话。只执行审核器重建的语句，任何拒绝均中止整个业务事务。
 */
@Slf4j
@RequiredArgsConstructor
public final class PluginDatabaseSession {
    private final Connection connection;
    private final PluginAttachmentStore attachments;
    private final String pluginId;
    private final String operation;
    private final JsonNode database;
    private final JsonNode input;
    private final UserInfo user;
    private final OperationScope scope;
    private final String publicKind;
    private final boolean files;
    private final Map<Long, String> previousFiles = new HashMap<>();
    private final Map<String, String> availableFiles = new HashMap<>();
    private final Set<String> availableLinks = new HashSet<>();
    private final Set<String> written = new HashSet<>();
    private Map<String, String> upload = Map.of();
    private boolean attached;
    private int statements;
    private int rows;

    /**
     * 登记当前事务唯一的上传文件。
     *
     * @param file 宿主已鉴权的文件
     * @return 本次新分配的附件键及原始名称
     */
    public Map<String, String> addUpload(MultipartFile file) {
        if (!files || publicKind != null || !upload.isEmpty()) {
            throw new AccessDeniedException("当前操作不允许上传附件");
        }
        upload = attachments.addAttachment(pluginId, file);
        return upload;
    }

    /**
     * 逐条检查来自隔离进程的请求，不记录业务值、凭据或原始 SQL。
     *
     * @param message 最终映射语句与参数
     * @return 查询行或写入结果
     */
    public Object executeStatement(JsonNode message) {
        Long actor = user == null ? null : user.getUserId();
        String fingerprint = DigestUtils.sha256Hex(message.path("sql").asString(""));
        try {
            if (++statements > 20) {
                throw new AccessDeniedException("单次插件操作超过语句上限");
            }
            PluginSqlReview plan = new PluginSqlReview(message, database, operation, user, scope, publicKind, files, input);
            boolean insert = "insert".equals(plan.getAction());
            boolean query = "select".equals(plan.getAction());
            int keys = insert ? Statement.RETURN_GENERATED_KEYS : Statement.NO_GENERATED_KEYS;
            // 这里是唯一物理执行点。SQL 和参数均取自已完成权限过滤的计划。
            try (PreparedStatement statement = connection.prepareStatement(plan.getSql(), keys)) {
                statement.setQueryTimeout(3);
                int index = 1;
                for (Object value : plan.getParameters()) {
                    statement.setObject(index++, value);
                }
                Object result = query ? getRows(statement, plan) : applyChange(statement, plan);
                log.info("插件数据库语句已执行，插件={}，操作={}，账号={}，表={}，类型={}，摘要={}",
                        pluginId, operation, actor, plan.getTable(), plan.getAction(), fingerprint);
                return result;
            }
        } catch (SQLException exception) {
            log.warn("插件数据库执行失败，插件={}，操作={}，账号={}，摘要={}，错误码={}",
                    pluginId, operation, actor, fingerprint, exception.getErrorCode());
            if (exception.getErrorCode() == 1062) {
                throw new IllegalArgumentException("记录已存在，请刷新后重试");
            }
            throw new ServiceException("插件数据库操作失败，事务已中止");
        } catch (AccessDeniedException exception) {
            // 仅记录审核器的拒绝原因，不把插件提交的 SQL 或业务参数写入日志。
            log.warn("插件数据库请求被拒绝，插件={}，操作={}，账号={}，摘要={}，原因={}",
                    pluginId, operation, actor, fingerprint, exception.getMessage());
            throw exception;
        }
    }

    /**
     * 限制单条及累计返回行数，仅登记经过范围过滤后实际读到的附件引用。
     *
     * @param statement 已绑定参数的查询
     * @param plan 审核计划
     * @return 通过过滤的行
     * @throws SQLException 读取结果失败
     */
    private List<Map<String, Object>> getRows(PreparedStatement statement, PluginSqlReview plan) throws SQLException {
        List<Map<String, Object>> result = new ArrayList<>();
        statement.setMaxRows(plan.getLimit() + 1);
        try (ResultSet cursor = statement.executeQuery()) {
            ResultSetMetaData metadata = cursor.getMetaData();
            while (cursor.next()) {
                if (result.size() == plan.getLimit() || ++rows > 300) {
                    throw new AccessDeniedException("插件查询结果过多，请缩小查询范围");
                }
                Map<String, Object> row = new LinkedHashMap<>();
                for (int column = 1; column <= metadata.getColumnCount(); column++) {
                    row.put(metadata.getColumnLabel(column), cursor.getObject(column));
                }
                if (row.get("id") instanceof Number id && row.containsKey("file_key")) {
                    previousFiles.put(id.longValue(), (String) row.get("file_key"));
                }
                if ("download".equals(publicKind)) {
                    if (files && row.get("file_key") instanceof String key && row.get("file_name") instanceof String name) {
                        availableFiles.put(key, name);
                    } else if (row.get("file_key") == null && row.get("download_url") instanceof String url) {
                        availableLinks.add(url);
                    }
                }
                result.add(row);
            }
        }
        return result;
    }

    /**
     * 每张获准表每次操作至多改变一行，附件替换与释放绑定实际变更的记录。
     *
     * @param statement 已绑定参数的写入语句
     * @param plan 审核计划
     * @return 影响行数和新增主键
     * @throws SQLException 写入失败
     */
    private Map<String, Object> applyChange(PreparedStatement statement, PluginSqlReview plan) throws SQLException {
        if (!written.add(plan.getTable())) {
            throw new AccessDeniedException("同一操作不能重复修改同一张表");
        }
        // 业务记录的目标和修订号必须与原始请求一致，隔离进程无法将一次操作改指向另一行。
        if (plan.getTargetId() != null && !"sequence".equals(database.get(plan.getTable()).get("scope").asString())) {
            if (input == null || !plan.getTargetId().toString().equals(input.path("id").asString(""))) {
                throw new AccessDeniedException("数据库写入目标与本次请求不一致");
            }
            for (String column : List.of("revision", "version")) {
                if (plan.getRule().path("select").valueStream().noneMatch(item -> column.equals(item.asString()))) {
                    continue;
                }
                Long expected = plan.getExpectedVersion();
                if (expected == null || !expected.toString().equals(input.path(column).asString(""))
                        || "update".equals(plan.getAction()) && !Objects.equals(plan.getChanges().get(column),
                                Math.incrementExact(expected))) {
                    throw new AccessDeniedException("数据库修订号与本次请求不一致");
                }
            }
        }
        Object key = plan.getChanges().get("file_key");
        boolean replacing = plan.getChanges().containsKey("file_key") || "delete".equals(plan.getAction())
                && plan.getRule().path("select").valueStream().anyMatch(column -> "file_key".equals(column.asString()));
        if (key != null && (!key.equals(upload.get("_fileKey")) || attached
                || !Objects.equals(upload.get("_fileName"), plan.getChanges().get("file_name")))) {
            throw new AccessDeniedException("只能引用本次上传的附件");
        }
        if (replacing && plan.getTargetId() != null && !previousFiles.containsKey(plan.getTargetId())) {
            throw new AccessDeniedException("修改附件前必须读取有权维护的目标记录");
        }
        if (statement.executeUpdate() != 1) {
            throw new IllegalArgumentException("目标已变化或无权操作，请刷新后重试");
        }
        if (key != null) {
            attached = true;
        }
        String oldKey = previousFiles.get(plan.getTargetId());
        if (replacing && oldKey != null) {
            attachments.releaseAttachment(pluginId, oldKey);
        }
        if ("insert".equals(plan.getAction())) {
            try (ResultSet generated = statement.getGeneratedKeys()) {
                if (!generated.next()) {
                    throw new SQLException("新增记录没有生成主键");
                }
                return Map.of("affected", 1, "id", generated.getLong(1));
            }
        }
        return Map.of("affected", 1);
    }

    /**
     * 提交前验证上传已落库，禁止公开下载借用未通过发布状态过滤的附件。
     *
     * @param result 隔离进程返回的数据
     */
    void verifyResult(JsonNode result) {
        if (!upload.isEmpty() && !attached) {
            throw new AccessDeniedException("本次附件未关联业务记录");
        }
        if ("download".equals(publicKind) && !result.isNull()) {
            // 不接受隔离进程另行拼装的跳转地址、文件名或其他平台的附件。
            String key = result.path("fileKey").asString(null);
            String name = result.path("fileName").asString(null);
            String link = result.path("downloadUrl").asString(null);
            boolean permitted = key == null ? name == null && availableLinks.contains(link)
                    : link == null && name != null && name.equals(availableFiles.get(key));
            if (!permitted) {
                throw new AccessDeniedException("下载目标与本次查询可见的发布记录不一致");
            }
        }
    }
}
