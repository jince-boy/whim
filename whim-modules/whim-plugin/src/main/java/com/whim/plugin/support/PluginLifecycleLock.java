package com.whim.plugin.support;

import com.baomidou.lock.LockInfo;
import com.baomidou.lock.LockTemplate;
import com.baomidou.lock.annotation.Lock4j;
import com.baomidou.lock.spring.boot.autoconfigure.Lock4jProperties;
import com.whim.core.exception.ServiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.function.Supplier;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 按插件串行管理版本，菜单交接期间才与系统组织写操作互斥。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginLifecycleLock {
    private final LockTemplate locks;
    private final Lock4jProperties properties;

    /**
     * 在同一标识的所有版本间互斥，使用 Redisson 自动续期，持锁至事务和资源交接完成。
     *
     * @param pluginId 从已核验的归档或安装记录取得的标识
     * @param operation 管理操作
     * @param <T> 操作结果类型
     * @return 操作结果
     */
    @Lock4j(name = "plugin:lifecycle", keys = "#pluginId")
    public <T> T execute(String pluginId, Supplier<T> operation) {
        return operation.get();
    }

    /**
     * 宿主异常退出后，等候上个进程的 Redisson 看门狗锁过期，复用同一把插件锁。
     *
     * @param pluginId 启动扫描得到的插件标识
     * @param operation 恢复、清理或核实部署记录的动作
     */
    @Lock4j(name = "plugin:lifecycle", keys = "#pluginId", acquireTimeout = 35000)
    public void restore(String pluginId, Runnable operation) {
        operation.run();
    }

    /**
     * 在安装行已锁定、迁移及启动已结束后获取组织锁，直至菜单和角色关联提交或回滚。
     */
    public void lockOrganization() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("插件菜单变更必须处于管理事务中");
        }
        // 与项目 @Lock4j(name = "system:organization") 的空 keys 格式保持一致，嵌套菜单服务可重入。
        LockInfo lock = locks.lock(properties.getLockKeyPrefix() + ":system:organization#");
        if (lock == null) {
            throw new ServiceException("组织权限正在变更，请稍后重试");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 在回收旧版资源前结束组织互斥。
             *
             * @return 事务回调顺序
             */
            @Override
            public int getOrder() {
                return Ordered.HIGHEST_PRECEDENCE;
            }

            /**
             * 数据库提交或回滚完成后释放组织锁。
             *
             * @param status 事务完成状态
             */
            @Override
            public void afterCompletion(int status) {
                if (!locks.releaseLock(lock)) {
                    log.error("插件菜单变更完成后组织锁释放失败，事务状态={}", status);
                }
            }
        });
    }
}
