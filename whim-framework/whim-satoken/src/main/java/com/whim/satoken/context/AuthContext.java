package com.whim.satoken.context;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpLogic;
import com.whim.core.auth.AuthenticationContext;
import com.whim.core.auth.model.UserInfo;
import com.whim.core.exception.UnauthenticatedException;
import com.whim.satoken.constants.AuthSessionKeys;
import com.whim.satoken.security.StpAuthManager;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * @author Jince
 * @date 2026/04/13
 * @description 基于 Sa-Token 的认证上下文实现。
 * 通过 {@link StpAuthManager} 动态识别当前请求所属的账号体系，避免与具体体系常量耦合。
 */
public class AuthContext implements AuthenticationContext {

    /**
     * 由当前账号体系检查二次认证，不向插件传递令牌和验证密钥。
     *
     * @param service 二次认证服务名
     * @return 当前会话是否已通过验证
     */
    @Override
    public boolean isSafe(String service) {
        return getRequiredCurrentStpLogic().isSafe(service);
    }

    /**
     * 获取当前登录用户信息。
     *
     * @return 当前登录用户信息
     */
    @Override
    public UserInfo getCurrentUserInfo() {
        UserInfo userInfo = getCurrentUserInfoOrNull();
        if (Objects.isNull(userInfo)) {
            throw new UnauthenticatedException("登录授权信息已失效，请重新登录");
        }
        return userInfo;
    }

    /**
     * 判断当前请求是否已完成登录认证，后台任务没有登录身份。
     *
     * @return true 表示当前请求已登录
     */
    @Override
    public boolean isLogin() {
        // 定时清理等后台任务也会触发审计填充，不应访问不存在的 Servlet 上下文。
        return RequestContextHolder.getRequestAttributes() != null && StpAuthManager.isLogin();
    }

    /**
     * 捕获已认证的令牌，在后台线程校验原会话是否仍然有效。
     *
     * @return 不依赖 Servlet 请求上下文的会话检查器
     */
    @Override
    public BooleanSupplier getSessionValidityCheck() {
        StpLogic logic = getRequiredCurrentStpLogic();
        String token = logic.getTokenValue();
        String loginId = logic.getLoginIdAsString();
        // 指定令牌查询不会把后台心跳计为用户活动，也不会为已注销的令牌重建会话。
        return () -> {
            if (!loginId.equals(Objects.toString(logic.getLoginIdByToken(token), null))) {
                return false;
            }
            SaSession session = logic.getTokenSessionByToken(token, false);
            return session != null && session.get(AuthSessionKeys.LOGIN_USER) instanceof UserInfo userInfo
                    && loginId.equals(String.valueOf(userInfo.getUserId()));
        };
    }

    /**
     * 获取当前请求所属的 Sa-Token 账号体系。
     *
     * @return 当前请求所属的 Sa-Token 账号体系
     */
    private StpLogic getRequiredCurrentStpLogic() {
        StpLogic stpLogic = StpAuthManager.getCurrentStpLogic();
        if (Objects.isNull(stpLogic)) {
            throw new UnauthenticatedException("登录授权信息已失效，请重新登录");
        }
        return stpLogic;
    }

    /**
     * 获取当前登录用户信息，缺失时返回 null。
     *
     * @return 当前登录用户信息
     */
    private UserInfo getCurrentUserInfoOrNull() {
        if (!isLogin()) {
            return null;
        }
        SaSession tokenSession = getRequiredCurrentStpLogic().getTokenSession(false);
        if (Objects.isNull(tokenSession)) {
            return null;
        }
        Object userInfo = tokenSession.get(AuthSessionKeys.LOGIN_USER);
        if (userInfo instanceof UserInfo currentUserInfo) {
            return currentUserInfo;
        }
        return null;
    }
}
