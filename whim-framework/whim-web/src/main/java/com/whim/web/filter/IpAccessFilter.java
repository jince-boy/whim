package com.whim.web.filter;

import com.whim.core.auth.IpAccessPolicy;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.utils.IPUtils;
import com.whim.web.model.Result;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 在解析业务请求前统一检查来源 IP。
 */
@RequiredArgsConstructor
public class IpAccessFilter extends OncePerRequestFilter {
    private final IpAccessPolicy ipAccessPolicy;
    private final JsonMapper jsonMapper;

    /**
     * 校验容器解析的来源地址，只有允许访问的请求才进入后续过滤器。
     *
     * @param request 当前请求
     * @param response 当前响应
     * @param filterChain 后续过滤器链
     * @throws IOException 响应写入失败
     * @throws ServletException 后续请求处理失败
     */
    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        try {
            ipAccessPolicy.checkIpAccess(IPUtils.getClientIpAddress(request));
        } catch (AccessDeniedException exception) {
            // 此时尚未进入 MVC，直接写出项目统一的 403，避免共享缓存保存某个 IP 的拒绝结果。
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            jsonMapper.writeValue(response.getOutputStream(), Result.permissionDenied(exception.getMessage()));
            return;
        }
        filterChain.doFilter(request, response);
    }
}
