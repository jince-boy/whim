package com.whim.controller.plugin;

import com.whim.log.annotation.Log;
import com.whim.log.enums.LogType;
import com.whim.plugin.model.dto.PluginActivationDTO;
import com.whim.plugin.model.dto.PluginOperationDTO;
import com.whim.plugin.model.dto.PluginUninstallDTO;
import com.whim.plugin.service.impl.PluginRuntimeService;
import com.whim.satoken.annotation.SystemCheckLogin;
import com.whim.satoken.annotation.SystemCheckPermission;
import com.whim.web.model.Result;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;

import java.util.Map;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 后台插件启停、页面和操作调用入口。
 */
@RestController
@SystemCheckLogin
@RequestMapping("/system/plugin")
@RequiredArgsConstructor
public class PluginRuntimeController {
    private final PluginRuntimeService runtime;

    /**
     * 配置插件状态和本版本允许使用的能力。
     *
     * @param change 安装记录、启用状态和全部选中的能力
     * @return 配置结果
     */
    @PostMapping("/configure")
    @SystemCheckPermission("system:plugin:configure")
    @Log(title = "配置插件启停和授权", type = LogType.UPDATE)
    public Result<Void> configurePlugin(@Valid @RequestBody PluginActivationDTO change) {
        runtime.configurePlugin(change);
        return Result.success("插件配置已保存");
    }

    /**
     * 卸载指定的插件安装版本。
     *
     * @param parameter 安装记录和数据保留选择
     * @return 是否已完成卸载及所选清理操作
     */
    @DeleteMapping("/uninstall")
    @SystemCheckPermission("system:plugin:uninstall")
    @Log(title = "卸载插件版本", type = LogType.DELETE)
    public Result<Boolean> uninstallPlugin(@Valid @ModelAttribute PluginUninstallDTO parameter) {
        boolean completed = runtime.uninstallPlugin(parameter);
        if (!completed) {
            return Result.success("插件已卸载，数据清理尚未完成，请检查后台日志，重启后会自动重试", false);
        }
        return Result.success(parameter.getKeepData() ? "插件版本已卸载" : "插件版本、业务表和业务附件已删除", true);
    }

    /**
     * 加载角色获准打开的插件页面。
     *
     * @param pluginId 插件标识
     * @return 页面及当前可用操作
     */
    @GetMapping("/workspace")
    public Result<Map<String, Object>> getPluginPage(@RequestParam String pluginId) {
        return Result.success("插件页面已加载", runtime.getPluginPage(pluginId));
    }

    /**
     * 执行插件声明的后台操作。
     *
     * @param command 插件标识、操作码及参数
     * @return 插件操作结果
     */
    @PostMapping(value = "/invoke", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Result<JsonNode> invokePlugin(@Valid @RequestBody PluginOperationDTO command) {
        return Result.success("插件操作成功", runtime.invokePlugin(command, null));
    }

    /**
     * 执行同时包含私有附件上传的插件操作。
     *
     * @param command 插件标识、操作码和业务参数的 JSON 分段
     * @param file 本次操作要保存的私有附件
     * @return 插件操作结果
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<JsonNode> uploadPluginFile(@Valid @RequestPart("command") PluginOperationDTO command,
                                             @RequestPart("file") MultipartFile file) {
        return Result.success("插件附件已保存", runtime.invokePlugin(command, file));
    }

    /**
     * 下载本安装版本中由登录账号上传的个人附件。
     *
     * @param command 插件标识、下载操作及附件标识
     * @param response 附件流响应
     */
    @PostMapping(value = "/download", consumes = MediaType.APPLICATION_JSON_VALUE)
    public void downloadPluginFile(@Valid @RequestBody PluginOperationDTO command, HttpServletResponse response) {
        runtime.downloadAttachment(runtime.getPrivateAttachment(command), response);
    }
}
