package com.whim.controller.plugin;

import com.whim.plugin.service.impl.PluginRuntimeService;
import com.whim.plugin.support.PluginAttachmentStore;
import com.whim.web.model.Result;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
    private final PluginAttachmentStore attachments;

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
        return Result.success("查询成功", runtime.getPublicResult(parameters, "json"));
    }

    /**
     * 分发插件当前公开的附件或经校验的下载链接。
     *
     * @param parameters 插件标识、操作码及筛选条件
     * @param response 下载或跳转响应
     * @return 没有可用文件时的错误结果
     * @throws IOException 写入下载响应失败
     */
    @GetMapping("/download")
    public Result<Void> downloadPluginFile(@RequestParam Map<String, String> parameters, HttpServletResponse response)
            throws IOException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        JsonNode item = runtime.getPublicResult(parameters, "download");
        if (item == null || !item.isObject()) {
            return Result.error(HttpStatus.NOT_FOUND, "暂无可下载的版本");
        }
        if (item.path("fileKey").isString()) {
            Path path = attachments.getAttachmentPath(parameters.get("pluginId"), item.get("fileKey").asString());
            if (!Files.isRegularFile(path)) {
                return Result.error(HttpStatus.NOT_FOUND, "插件附件不存在");
            }
            String name = item.path("fileName").asString("download").replaceAll("[\\p{Cntrl}/\\\\]", "_");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                    .filename(name, StandardCharsets.UTF_8).build().toString());
            response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setContentLengthLong(Files.size(path));
            Files.copy(path, response.getOutputStream());
        } else {
            URI url = URI.create(item.path("downloadUrl").asString(""));
            if (!("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()))
                    || url.getHost() == null || url.getRawUserInfo() != null) {
                throw new IllegalArgumentException("插件返回的下载链接无效");
            }
            response.setStatus(HttpServletResponse.SC_FOUND);
            response.setHeader(HttpHeaders.LOCATION, url.toASCIIString());
        }
        return null;
    }
}
