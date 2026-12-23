package com.whim.controller.plugin;

import cn.dev33.satoken.annotation.SaIgnore;
import com.whim.plugin.model.entity.PluginAttachment;
import com.whim.plugin.runtime.PluginSite;
import com.whim.plugin.service.impl.PluginRuntimeService;
import com.whim.web.model.Result;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import java.util.Map;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 根据安装版本的显式授权提供公开查询、附件下载和沙箱资源。
 */
@RestController
@RequestMapping("/pluginPublic")
@RequiredArgsConstructor
public class PublicPluginController {
    private final PluginRuntimeService runtime;
    private final PluginSite site;

    /**
     * 读取已发布版本的公开静态资源，供不透明来源的沙箱无凭据加载模块和样式。
     *
     * @param digest 完整安装包摘要
     * @param path 包内前端资源路径
     * @param destination 浏览器声明的资源用途
     * @return 资源内容或未找到状态
     */
    @SaIgnore
    @CrossOrigin(origins = "*", allowCredentials = "false")
    @GetMapping("/assets/{digest}/{*path}")
    public ResponseEntity<byte[]> getPluginAsset(@PathVariable String digest, @PathVariable String path,
            @RequestHeader(value = "Sec-Fetch-Dest", required = false) String destination) {
        // 禁止以宿主文档或持久化后台脚本的身份加载插件资源。跨域许可只适用于公开静态文件。
        byte[] content = site.getAsset(digest, path);
        if (content == null || "serviceworker".equals(destination) || "document".equals(destination)
                || "iframe".equals(destination)) {
            return ResponseEntity.notFound().build();
        }
        String media = switch (path.substring(path.lastIndexOf('.') + 1)) {
            case "js", "mjs" -> "text/javascript; charset=utf-8";
            case "css" -> "text/css; charset=utf-8";
            case "json" -> "application/json";
            case "woff", "woff2", "ttf" -> "font/" + path.substring(path.lastIndexOf('.') + 1);
            case "jpg", "jpeg" -> "image/jpeg";
            case "svg" -> "image/svg+xml";
            case "ico" -> "image/x-icon";
            case "png", "webp", "gif", "avif" -> "image/" + path.substring(path.lastIndexOf('.') + 1);
            default -> null;
        };
        if (media == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, media)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .header("Cross-Origin-Resource-Policy", "cross-origin")
                .header("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'; sandbox")
                .body(content);
    }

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
