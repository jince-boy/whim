package com.whim.plugin.database;

import com.whim.core.auth.AuthenticationContext;
import com.whim.core.auth.model.UserInfo;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.mybatisplus.permission.OperationScope;
import com.whim.plugin.config.PluginRuntimeProperties;
import com.whim.plugin.model.dto.PluginOperationDTO;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.support.PluginAttachmentStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;

import java.sql.PreparedStatement;
import java.util.Set;
import java.util.function.Function;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 在宿主事务内执行已审批的插件数据库操作，连接和凭据只留在宿主。
 */
@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class PluginDatabaseGateway {
    private final JdbcOperations jdbc;
    private final PluginDatabasePolicy policy;
    private final PluginRuntimeProperties properties;
    private final AuthenticationContext authentication;
    private final PluginAttachmentStore attachments;

    /**
     * 启用前检查宿主已部署的业务表，不读取业务记录。
     *
     * @param digest 宿主已审核的安装包摘要
     * @param manifest 插件清单
     */
    @Transactional(readOnly = true)
    public void verifyTables(String digest, JsonNode manifest) {
        if (!properties.getDatabaseDigests().contains(digest)) {
            throw new AccessDeniedException("该安装包的数据库操作尚未通过宿主审核");
        }
        JsonNode database = policy.getApprovedDatabase(manifest);
        try {
            jdbc.execute((ConnectionCallback<Void>) connection -> {
                // 表名只能来自宿主审核过的策略，避免用安装包或调用者提供的标识符拼接 SQL。
                for (String table : database.propertyNames()) {
                    try (PreparedStatement statement = connection.prepareStatement(
                            "SELECT id,deleted FROM " + table + " WHERE 1=0")) {
                        statement.setQueryTimeout(2);
                        statement.executeQuery().close();
                    }
                }
                return null;
            });
        } catch (DataAccessException exception) {
            log.warn("插件业务表检查失败，插件={}，原因={}", manifest.path("pluginId").asString(),
                    exception.getClass().getSimpleName());
            throw new ServiceException("宿主无法访问已审批的插件业务表，请检查数据库迁移和表权限");
        }
    }

    /**
     * 在锁定活动版本的宿主事务中执行插件操作，审核或结果校验失败时整体回滚。
     *
     * @param plugin 宿主锁定的安装版本
     * @param manifest 已通过宿主校验的活动版本清单
     * @param command 已授权操作
     * @param grants 已批准能力
     * @param publicKind 公开请求类型，后台调用为空
     * @param invocation 宿主控制的固定模板调用
     * @return 完成审核的操作响应
     */
    public JsonNode executeOperation(InstalledPlugin plugin, JsonNode manifest, PluginOperationDTO command, Set<String> grants,
                                     String publicKind, Function<PluginDatabaseSession, JsonNode> invocation) {
        String pluginId = manifest.get("pluginId").asString();
        String operation = command.getOperation();
        // 仅凭插件标识无法取得其他发布者的业务数据，宿主还必须批准安装包确切摘要。
        if (!grants.contains("plugin.storage") || !properties.getDatabaseDigests().contains(plugin.getSha256())) {
            throw new AccessDeniedException("当前安装版本未获数据库访问授权");
        }
        JsonNode database = policy.getApprovedDatabase(manifest);
        UserInfo user = publicKind == null ? authentication.getCurrentUserInfo() : null;
        OperationScope scope = user == null ? null : OperationScope.getScope(user, "plugin:" + pluginId + ":" + operation);
        Long actor = user == null ? null : user.getUserId();
        // 宿主还需提交安装行锁和附件变更，不能在声明式操作返回时提前记录提交成功。
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 记录本次插件操作所属宿主事务的最终状态。
             *
             * @param status 宿主事务完成状态
             */
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    log.info("插件数据库事务已提交，插件={}，操作={}，账号={}", pluginId, operation, actor);
                } else {
                    log.warn("插件数据库事务未正常提交，插件={}，操作={}，账号={}，状态={}", pluginId, operation, actor, status);
                }
            }
        });
        // 复用当前事务绑定的连接，不在持有版本锁时从同一连接池再次借用连接。
        return jdbc.execute((ConnectionCallback<JsonNode>) connection -> {
            PluginDatabaseSession session = new PluginDatabaseSession(connection, attachments, plugin.getId(), pluginId, operation,
                    database, command.getInput(), user, scope, publicKind, grants.contains("files.download"),
                    publicKind == null && grants.contains("files.upload"));
            JsonNode response = invocation.apply(session);
            session.verifyResult(response);
            return response;
        });
    }
}
