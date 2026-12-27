package com.whim.plugins.apppackage.controller;

import com.whim.plugins.apppackage.model.dto.ApplicationAddDTO;
import com.whim.plugins.apppackage.model.dto.ApplicationUpdateDTO;
import com.whim.plugins.apppackage.model.vo.ApplicationVO;
import com.whim.plugins.apppackage.service.ApplicationService;
import com.whim.satoken.annotation.SystemCheckPermission;
import com.whim.web.model.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 维护软件包管理共用的应用目录。
 */
@RestController
@RequestMapping("/application")
@RequiredArgsConstructor
public class ApplicationController {
    private final ApplicationService applications;

    /**
     * 获取可切换的应用。
     *
     * @return 应用目录
     */
    @GetMapping("/list")
    @SystemCheckPermission("plugin:appPackage:applications")
    public Result<List<ApplicationVO>> getApplications() {
        return Result.success(applications.getApplications());
    }

    /**
     * 创建应用并初始化发布渠道。
     *
     * @param request 应用标识和名称
     * @return 操作结果
     */
    @PostMapping("/add")
    @SystemCheckPermission("plugin:appPackage:addApp")
    public Result<Void> addApplication(@Valid @RequestBody ApplicationAddDTO request) {
        applications.addApplication(request);
        return Result.success("应用已创建");
    }

    /**
     * 修改应用名称。
     *
     * @param request 应用名称与修订号
     * @return 操作结果
     */
    @PostMapping("/update")
    @SystemCheckPermission("plugin:appPackage:updateApp")
    public Result<Void> updateApplication(@Valid @RequestBody ApplicationUpdateDTO request) {
        applications.updateApplication(request);
        return Result.success("应用名称已更新");
    }
}
