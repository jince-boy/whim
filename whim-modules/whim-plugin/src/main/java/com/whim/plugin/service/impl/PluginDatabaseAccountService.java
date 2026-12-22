package com.whim.plugin.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.exception.ServiceException;
import com.whim.plugin.mapper.PluginDatabaseAccountMapper;
import com.whim.plugin.model.entity.PluginDatabaseAccount;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 账号操作独立于插件启用事务提交，宿主异常退出后仍能定位待回收账号。
 */
@Service
public class PluginDatabaseAccountService extends ServiceImpl<PluginDatabaseAccountMapper, PluginDatabaseAccount> {

    /**
     * 在首次授予表权限之前独立提交账号归属。
     *
     * @param username 新创建的专属账号
     * @param databaseKey 当前宿主数据库标识
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void addAccount(String username, String databaseKey) {
        PluginDatabaseAccount account = new PluginDatabaseAccount();
        account.setUsername(username);
        account.setDatabaseKey(databaseKey);
        if (!save(account)) {
            throw new ServiceException("无法登记插件数据库账号，已取消授权");
        }
    }

    /**
     * 仅在 MySQL 确认账号已撤销后清除登记。
     *
     * @param username 已回收的账号
     * @param databaseKey 当前宿主数据库标识
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void deleteAccount(String username, String databaseKey) {
        lambdaUpdate().eq(PluginDatabaseAccount::getUsername, username)
                .eq(PluginDatabaseAccount::getDatabaseKey, databaseKey).remove();
    }
}
