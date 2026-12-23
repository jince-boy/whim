package com.whim.controller.plugin;

import com.whim.plugin.model.dto.PluginRouteDTO;
import com.whim.plugin.service.impl.PluginRuntimeService;
import com.whim.satoken.annotation.SystemCheckLogin;
import com.whim.web.model.Result;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/23
 * @description 登录用户访问当前插件已登记的浏览器业务接口。
 */
@RestController
@SystemCheckLogin
@RequestMapping("/system/pluginApi/{pluginId}")
@RequiredArgsConstructor
public class PluginApiController {
    private final PluginRuntimeService runtime;
    private final JsonMapper mapper;

    /**
     * 用查询参数调用插件的 GET 操作。
     *
     * @param paths 插件标识与业务路由
     * @param parameters 查询参数
     * @param request 当前请求及工作区请求头
     * @return 插件业务响应
     */
    @GetMapping("/{*path}")
    public Result<JsonNode> getPluginResult(@PathVariable Map<String, String> paths,
            @RequestParam Map<String, String> parameters, HttpServletRequest request) {
        return invoke(paths, mapper.valueToTree(parameters), request);
    }

    /**
     * 按请求方法和路径匹配插件写操作。
     *
     * @param paths 插件标识与业务路由
     * @param input JSON 业务参数
     * @param request 当前请求及工作区请求头
     * @return 插件业务响应
     */
    @RequestMapping(value = "/{*path}", method = {RequestMethod.POST, RequestMethod.PUT,
            RequestMethod.PATCH, RequestMethod.DELETE})
    public Result<JsonNode> updatePluginResource(@PathVariable Map<String, String> paths,
            @RequestBody JsonNode input, HttpServletRequest request) {
        return invoke(paths, input, request);
    }

    /**
     * 仅从 HTTP 映射和请求头读取定位信息，业务参数不能覆盖工作区身份。
     *
     * @param paths 当前匹配的路由
     * @param input 业务对象
     * @param request 当前请求
     * @return 统一业务响应
     */
    private Result<JsonNode> invoke(Map<String, String> paths, JsonNode input, HttpServletRequest request) {
        PluginRouteDTO route = new PluginRouteDTO(paths.get("pluginId"), request.getMethod(), paths.get("path"),
                request.getHeader("X-Plugin-Revision"), request.getHeader("X-Plugin-Activation"),
                request.getHeader("X-Plugin-Page"), input);
        return Result.success("插件操作成功", runtime.invokePluginRoute(route));
    }
}
