package com.whim.plugin.sdk.runtime;

import com.whim.core.auth.AuthenticationContext;
import com.whim.core.auth.model.UserInfo;
import com.whim.core.exception.UnauthenticatedException;
import lombok.RequiredArgsConstructor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 绑定宿主裁剪后的单次身份快照，调用结束后自动恢复匿名状态。
 */
@RequiredArgsConstructor
public final class PluginAuthentication implements AuthenticationContext {
    private static final ScopedValue<UserInfo> CURRENT = ScopedValue.newInstance();
    private static final ScopedValue<Boolean> INTERNAL = ScopedValue.newInstance();
    private final HostTransport transport;

    /**
     * 调用依赖服务时遮蔽来源插件的身份，禁止借用用户权限访问宿主服务。
     *
     * @param action 依赖服务
     * @param <T> 响应类型
     * @return 服务响应
     */
    public static <T> T invokeWithoutIdentity(Supplier<T> action) {
        return ScopedValue.where(INTERNAL, true).call(action::get);
    }

    /**
     * 供宿主判断当前线程是否处于已认证的插件请求内。
     *
     * @return 当前是否绑定了插件身份
     */
    public static boolean hasIdentity() {
        return CURRENT.isBound() && !INTERNAL.orElse(false);
    }

    /**
     * 在当前操作内使用宿主身份，禁止跨调用继承上一用户的权限。
     *
     * @param user 本次操作的最小登录快照
     * @param action 本次受限的业务调用
     * @param <T> 业务返回类型
     * @return 业务结果
     * @throws ReflectiveOperationException 控制器调用失败
     */
    public static <T> T invoke(UserInfo user, ScopedValue.CallableOp<T, ReflectiveOperationException> action)
            throws ReflectiveOperationException {
        return ScopedValue.where(CURRENT, user).call(action);
    }

    /**
     * 获取当前插件操作的授权信息。
     *
     * @return 当前登录快照
     */
    @Override
    public UserInfo getCurrentUserInfo() {
        if (!hasIdentity()) {
            throw new UnauthenticatedException("当前插件操作需要登录");
        }
        return CURRENT.orElseThrow(() -> new UnauthenticatedException("当前插件操作需要登录"));
    }

    /**
     * 判断本次调用是否由已登录用户发起。
     *
     * @return 是否有当前登录快照
     */
    @Override
    public boolean isLogin() {
        return hasIdentity();
    }

    /**
     * 通过宿主会话核验二次认证结果，不向插件复制口令或密钥。
     *
     * @param service 二次认证服务
     * @return 当前用户是否通过校验
     */
    @Override
    public boolean isSafe(String service) {
        if (!isLogin()) {
            return false;
        }
        try {
            return transport.call("session.safe", service).asBoolean(false);
        } catch (IOException exception) {
            throw new UncheckedIOException("检查当前二次认证状态失败", exception);
        }
    }

    /**
     * 将有效范围限制在原请求内部，不允许离开管道后继续借用登录身份。
     *
     * @return 本次身份是否仍绑定
     */
    @Override
    public BooleanSupplier getSessionValidityCheck() {
        UserInfo original = getCurrentUserInfo();
        return () -> CURRENT.orElse(null) == original;
    }
}
