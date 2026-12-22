package com.whim.plugin.sdk.config;

import com.whim.core.auth.AuthenticationContext;
import com.whim.core.auth.model.UserInfo;
import com.whim.core.exception.AccessDeniedException;
import com.whim.satoken.annotation.SystemCheckPermission;
import com.whim.satoken.annotation.SystemCheckRole;
import com.whim.satoken.annotation.SystemCheckSafe;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 在管道请求中校验类与方法上的项目认证注解。宿主另行校验真实权限。
 */
@Aspect
@Order(Ordered.HIGHEST_PRECEDENCE + 50)
@RequiredArgsConstructor
public class PluginAuthorizationAspect {
    private final AuthenticationContext authentication;

    /**
     * 逐项检查类和方法声明，不能用方法授权绕过类级要求。
     *
     * @param point 当前公开业务调用
     */
    @Before("execution(public * *(..)) && ("
            + "@within(com.whim.satoken.annotation.SystemCheckLogin) || @annotation(com.whim.satoken.annotation.SystemCheckLogin) || "
            + "@within(com.whim.satoken.annotation.SystemCheckPermission) || @annotation(com.whim.satoken.annotation.SystemCheckPermission) || "
            + "@within(com.whim.satoken.annotation.SystemCheckRole) || @annotation(com.whim.satoken.annotation.SystemCheckRole) || "
            + "@within(com.whim.satoken.annotation.SystemCheckSafe) || @annotation(com.whim.satoken.annotation.SystemCheckSafe))")
    public void authorize(JoinPoint point) {
        UserInfo user = authentication.getCurrentUserInfo();
        Class<?> type = point.getTarget().getClass();
        Method method = AopUtils.getMostSpecificMethod(((MethodSignature) point.getSignature()).getMethod(), type);
        for (AnnotatedElement element : List.<AnnotatedElement>of(type, method)) {
            SystemCheckPermission permission = AnnotatedElementUtils.findMergedAnnotation(element, SystemCheckPermission.class);
            if (permission != null && !user.isSuperAdministrator()
                    && !matches(user.getPermissionCodeSet(), permission.value(), permission.mode().name())
                    && Arrays.stream(permission.orRole()).noneMatch(group ->
                    matches(user.getRoleCodeSet(), group.split("\\s*,\\s*"), "AND"))) {
                throw new AccessDeniedException("没有当前插件操作权限");
            }
            SystemCheckRole role = AnnotatedElementUtils.findMergedAnnotation(element, SystemCheckRole.class);
            if (role != null && !matches(user.getRoleCodeSet(), role.value(), role.mode().name())) {
                throw new AccessDeniedException("当前账号缺少插件所需角色");
            }
            SystemCheckSafe safe = AnnotatedElementUtils.findMergedAnnotation(element, SystemCheckSafe.class);
            if (safe != null && !authentication.isSafe(safe.value())) {
                throw new AccessDeniedException("当前插件操作需要二次认证");
            }
        }
    }

    /**
     * 按注解的组合方式校验权限码或角色编码。
     *
     * @param granted 已获授权的编码
     * @param required 注解要求的编码
     * @param mode 注解组合方式
     * @return 是否满足授权要求
     */
    private boolean matches(Set<String> granted, String[] required, String mode) {
        return required.length > 0 && ("OR".equals(mode)
                ? Arrays.stream(required).anyMatch(granted::contains) : granted.containsAll(List.of(required)));
    }
}
