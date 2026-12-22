package com.whim.satoken.config;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.NotRoleException;
import cn.dev33.satoken.exception.NotSafeException;
import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.jwt.StpLogicJwtForSimple;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpInterface;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.strategy.SaAnnotationStrategy;
import cn.dev33.satoken.strategy.SaStrategy;
import com.whim.core.auth.AuthenticationContext;
import com.whim.core.auth.AuthenticationSession;
import com.whim.core.auth.model.UserInfo;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.UnauthenticatedException;
import com.whim.satoken.context.AuthContext;
import com.whim.satoken.constants.AuthSessionKeys;
import com.whim.satoken.security.StpAuthManager;
import com.whim.satoken.session.OnlineSessionIndex;
import com.whim.satoken.session.SaTokenAuthenticationSession;
import com.whim.satoken.service.StpInterfaceImpl;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.DispatcherType;
import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.NonNull;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Jince
 * @date 2026/04/13
 * @description Sa-Token 自动配置类，负责注册多账号体系、JWT 集成、认证上下文与认证会话组件。
 */
@AutoConfiguration
@ConfigurationProperties(prefix = "sa-token")
@EnableConfigurationProperties(SaTokenConfigure.class)
public class SaTokenConfigure implements WebMvcConfigurer {

    /**
     * 拦截器不校验登录的路径（Ant 风格），对应 YAML {@code sa-token.exclude-paths}。
     */
    @Getter
    @Setter
    private List<String> excludePaths = new ArrayList<>();

    /**
     * 注册 Sa-Token 拦截器；放行路径由 {@code sa-token.exclude-paths} 配置。
     *
     * @param registry MVC拦截器注册器
     */
    @Override
    public void addInterceptors(@NonNull InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> {
                    SaRouter.match("/system/**").check(r -> {
                        StpAuthManager.SYSTEM.checkLogin();
                        SaSession session = StpAuthManager.SYSTEM.getTokenSession(false);
                        // 旧快照没有独立的管理员身份，所有受保护入口都要求重新建立登录授权上下文。
                        if (session == null || !(session.get(AuthSessionKeys.LOGIN_USER) instanceof UserInfo)) {
                            StpAuthManager.SYSTEM.logout();
                            throw new UnauthenticatedException("登录授权信息已失效，请重新登录");
                        }
                    });
                }))
                .addPathPatterns("/**")
                .excludePathPatterns(excludePaths);
    }

    /**
     * 将认证异常映射到项目异常体系，保留原有 MVC 异常解析顺序。
     *
     * @param resolvers MVC 异常解析器列表
     */
    @Override
    public void extendHandlerExceptionResolvers(@NonNull List<HandlerExceptionResolver> resolvers) {
        resolvers.replaceAll(resolver -> (request, response, handler, exception) -> {
            Exception translated = translateAuthenticationException(exception);
            // 长连接因会话失效结束时，MVC 会再次分派；已提交的响应只能结束，不能追加 401 正文。
            if (request.getDispatcherType() == DispatcherType.ASYNC && response.isCommitted()
                    && translated instanceof UnauthenticatedException) {
                return new ModelAndView();
            }
            return resolver.resolveException(request, response, handler, translated);
        });
    }

    /**
     * Sa-Token 整合 JWT（Simple 模式）。
     */
    @Bean
    public StpLogic getStpLogicJwt() {
        return new StpLogicJwtForSimple();
    }

    /**
     * 配置项目注解解析和精确权限匹配，避免通配符隐式授予全部功能。
     */
    @PostConstruct
    public void rewriteSaStrategy() {
        SaAnnotationStrategy.instance.getAnnotation = AnnotatedElementUtils::getMergedAnnotation;
        SaStrategy.instance.hasElement = (elements, element) -> elements != null && elements.contains(element);
    }

    /**
     * 将 {@link StpAuthManager} 中所有账号体系的 StpLogic 注册到 Sa-Token。
     * 新增账号体系时，只需在 {@link StpAuthManager#allRegistered()} 中追加，此处无需改动。
     */
    @Bean
    public List<StpLogic> registeredStpLogics() {
        return StpAuthManager.allRegistered();
    }

    /**
     * 注册 Sa-Token 权限查询适配器。
     *
     * @return Sa-Token 权限查询接口实现
     */
    @Bean
    @ConditionalOnMissingBean(StpInterface.class)
    public StpInterface stpInterface() {
        return new StpInterfaceImpl();
    }

    /**
     * 注册认证上下文 Bean，对外暴露 {@link AuthenticationContext} 接口。
     * 业务代码通过注入 {@link AuthenticationContext} 获取当前登录身份信息。
     */
    @Bean
    @ConditionalOnMissingBean(AuthenticationContext.class)
    public AuthenticationContext authenticationContext() {
        return new AuthContext();
    }

    /**
     * 注册账号登录、在线会话查询及下线的统一入口。
     *
     * @param sessionIndex 在线会话索引
     * @param events 会话变更事件发布器
     * @return Sa-Token 认证会话实现
     */
    @Bean
    @ConditionalOnMissingBean(AuthenticationSession.class)
    public AuthenticationSession authenticationSession(OnlineSessionIndex sessionIndex, ApplicationEventPublisher events) {
        return new SaTokenAuthenticationSession(sessionIndex, events);
    }

    /**
     * 注册 Sa-Token 生命周期监听器，维护可按批次遍历的在线会话索引。
     *
     * @param redisson Redis 客户端
     * @return 在线会话索引
     */
    @Bean
    public OnlineSessionIndex onlineSessionIndex(RedissonClient redisson) {
        return new OnlineSessionIndex(redisson);
    }

    /**
     * 将异常链中的认证和授权失败转换为面向用户的提示。
     *
     * @param exception MVC 捕获的异常
     * @return 转换后的项目异常，未匹配时返回原异常
     */
    private Exception translateAuthenticationException(Exception exception) {
        Throwable cause = exception;
        for (int depth = 0; cause != null && depth < 20; depth++) {
            if (cause instanceof UnauthenticatedException || cause instanceof AccessDeniedException) {
                return exception;
            }
            if (cause instanceof NotLoginException notLogin) {
                String message = switch (notLogin.getType()) {
                    case NotLoginException.NOT_TOKEN -> "请先登录";
                    // 空闲超时和有效期届满都需要重新登录，过期记录被清理后也会查不到登录信息。
                    case NotLoginException.TOKEN_FREEZE, NotLoginException.TOKEN_TIMEOUT,
                         NotLoginException.INVALID_TOKEN -> "登录信息已过期，请重新登录";
                    case NotLoginException.BE_REPLACED -> "账号已在其他地方登录，请重新登录";
                    // 修改密码、调整权限和主动下线设备都会撤销会话，不能推断是管理员操作。
                    case NotLoginException.KICK_OUT -> "当前登录已结束，请重新登录";
                    default -> "登录信息已失效，请重新登录";
                };
                return new UnauthenticatedException(message, exception);
            }
            if (cause instanceof NotPermissionException || cause instanceof NotRoleException) {
                return new AccessDeniedException("用户没有权限", exception);
            }
            if (cause instanceof NotSafeException) {
                return new AccessDeniedException("请先完成二级认证", exception);
            }
            cause = cause.getCause();
        }
        return exception;
    }
}
