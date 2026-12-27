package com.whim.snailjob.server.handler;

import com.aizuda.snailjob.common.core.exception.SnailJobAuthenticationException;
import com.aizuda.snailjob.common.core.model.Result;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 单独处理 SnailJob 控制台的认证异常，保留原有登录失效响应。
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "com.aizuda.snailjob.server.web")
public class SnailJobAuthenticationExceptionHandler {

    /**
     * 记录被拒绝的控制台请求，并按 SnailJob 协议返回认证失败信息。
     *
     * @param exception 控制台认证异常
     * @param request 当前请求
     * @return 控制台用于识别登录状态的原始错误码及提示
     */
    @ExceptionHandler(SnailJobAuthenticationException.class)
    public Result<String> handleAuthenticationFailure(SnailJobAuthenticationException exception, HttpServletRequest request) {
        // 上游对登录失效、命名空间和权限错误共用 5001。提示文本只用于区分日志，不参与认证决策。
        if (exception.getMessage() != null && exception.getMessage().startsWith("Login expired")) {
            log.info("SnailJob 控制台登录已失效，请重新登录，方法={}，路径={}，状态码={}",
                    request.getMethod(), request.getRequestURI(), exception.getErrorCode());
        } else {
            log.warn("SnailJob 控制台认证失败，请检查命名空间和访问权限，方法={}，路径={}，状态码={}",
                    request.getMethod(), request.getRequestURI(), exception.getErrorCode());
        }
        return new Result<>(exception.getErrorCode(), exception.getMessage());
    }
}
