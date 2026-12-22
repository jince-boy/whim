package com.whim.controller.plugin;

import com.whim.plugin.service.impl.PluginRuntimeService;
import com.whim.plugin.model.entity.PluginAttachment;
import com.whim.web.model.Result;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import java.util.Map;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 根据安装版本的显式授权提供只读公开查询和附件下载。
 */
@RestController
@RequestMapping("/pluginPublic")
@RequiredArgsConstructor
public class PublicPluginController {
    private final PluginRuntimeService runtime;

    /**
     * 执行插件明确公开且由管理员同意的查询。
     *
     * @param parameters 插件标识、操作码及查询条件
     * @param response 禁止缓存更新检查结果
     * @return 插件公开查询结果
     */
    @GetMapping("/query")
    public Result<JsonNode> getPublicResult(@RequestParam Map<String, String> parameters, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return Result.success("查询成功", runtime.getPublicResult(parameters));
    }

    /**
     * 分发已经过宿主发布记录审核的附件。
     *
     * @param parameters 插件标识、操作码及筛选条件
     * @param response 附件流响应
     * @return 没有可用文件时的错误结果
     */
    @GetMapping("/download")
    public Result<Void> downloadPluginFile(@RequestParam Map<String, String> parameters, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        PluginAttachment attachment = runtime.getPublicAttachment(parameters);
        if (attachment == null) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            return Result.error(HttpStatus.NOT_FOUND, "暂无可下载的版本");
        }
        runtime.downloadAttachment(attachment, response);
        return null;
    }
}
