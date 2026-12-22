package com.whim.core.auth;

import com.whim.core.auth.model.UserInfo;

import java.util.function.BooleanSupplier;

/**
 * @author Jince
 * @date 2026/04/12
 * @description 当前请求认证上下文抽象，统一提供跨模块需要的登录身份与权限信息。
 */
public interface AuthenticationContext {
    /**
     * 获取当前登录用户信息。
     *
     * @return 当前登录用户信息
     */
    UserInfo getCurrentUserInfo();

    /**
     * 判断当前请求是否已经完成登录认证。
     *
     * @return true 表示当前请求已登录
     */
    boolean isLogin();

    /**
     * 校验当前登录会话是否已完成指定服务的二次认证，未接入该能力时拒绝。
     *
     * @param service 二次认证服务名
     * @return 当前会话是否通过二次认证
     */
    default boolean isSafe(String service) {
        return false;
    }

    /**
     * 获取当前会话的有效性检查器，供长连接在请求线程之外验证原登录身份。
     *
     * @return 只验证原会话且不延长其活跃期的检查器
     */
    BooleanSupplier getSessionValidityCheck();

    /**
     * 判断当前账号是否具有独立的超级管理员身份。
     *
     * @return 是否默认拥有全部功能和数据权限
     */
    default boolean isSuperAdministrator() {
        return getCurrentUserInfo().isSuperAdministrator();
    }

    /**
     * 获取当前登录用户ID。
     *
     * @return 当前登录用户ID
     */
    default Long getUserId() {
        return getCurrentUserInfo().getUserId();
    }

}
