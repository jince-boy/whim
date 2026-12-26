package dev.whim.plugins.testplugin.controller;

import com.whim.satoken.annotation.SystemCheckPermission;
import com.whim.web.model.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 插件页面访问权限入口。
 */
@RestController
public class PluginPageController {

    /**
     * 校验当前用户的插件页面访问权限。
     *
     * @return 页面访问授权结果
     */
    @GetMapping("/view")
    @SystemCheckPermission("plugin:test:view")
    public Result<Void> checkPageAccess() {
        return Result.success();
    }
}
