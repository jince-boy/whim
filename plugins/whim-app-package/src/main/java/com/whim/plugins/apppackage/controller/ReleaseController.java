package com.whim.plugins.apppackage.controller;

import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.plugins.apppackage.model.dto.ClientUpdateDTO;
import com.whim.plugins.apppackage.model.dto.DownloadDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseAddDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseChangeDTO;
import com.whim.plugins.apppackage.model.dto.ReleasePageDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseUpdateDTO;
import com.whim.plugins.apppackage.model.dto.RolloutDTO;
import com.whim.plugins.apppackage.model.vo.ClientUpdateVO;
import com.whim.plugins.apppackage.model.vo.DownloadVO;
import com.whim.plugins.apppackage.model.vo.ReleaseVO;
import com.whim.plugins.apppackage.service.ReleaseService;
import com.whim.satoken.annotation.SystemCheckPermission;
import com.whim.web.model.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 软件包管理操作和显式登记的客户端公开查询。
 */
@RestController
@RequestMapping("/release")
@RequiredArgsConstructor
public class ReleaseController {
    private final ReleaseService releases;

    /**
     * 查询版本。
     *
     * @param request 查询条件
     * @return 业务响应
     */
    @GetMapping("/page")
    @SystemCheckPermission("plugin:appPackage:page")
    public Result<PageDataVO<ReleaseVO>> getReleasePage(@Valid ReleasePageDTO request) {
        return Result.success(releases.getReleasePage(request));
    }

    /**
     * 新增草稿。
     *
     * @param request 请求信息
     * @return 业务响应
     */
    @PostMapping("/add")
    @SystemCheckPermission("plugin:appPackage:add")
    public Result<Long> addRelease(@Valid @RequestBody ReleaseAddDTO request) {
        return Result.success(releases.addRelease(request));
    }

    /**
     * 修改草稿。
     *
     * @param request 请求信息
     * @return 业务响应
     */
    @PostMapping("/update")
    @SystemCheckPermission("plugin:appPackage:update")
    public Result<Void> updateRelease(@Valid @RequestBody ReleaseUpdateDTO request) {
        releases.updateRelease(request);
        return Result.success("修改草稿成功");
    }

    /**
     * 上架版本。
     *
     * @param request 请求信息
     * @return 业务响应
     */
    @PostMapping("/publish")
    @SystemCheckPermission("plugin:appPackage:publish")
    public Result<Void> publishRelease(@Valid @RequestBody ReleaseChangeDTO request) {
        releases.publishRelease(request);
        return Result.success("上架版本成功");
    }

    /**
     * 下架版本。
     *
     * @param request 请求信息
     * @return 业务响应
     */
    @PostMapping("/withdraw")
    @SystemCheckPermission("plugin:appPackage:withdraw")
    public Result<Void> withdrawRelease(@Valid @RequestBody ReleaseChangeDTO request) {
        releases.withdrawRelease(request);
        return Result.success("下架版本成功");
    }

    /**
     * 删除版本。
     *
     * @param request 请求信息
     * @return 业务响应
     */
    @PostMapping("/delete")
    @SystemCheckPermission("plugin:appPackage:delete")
    public Result<Void> deleteRelease(@Valid @RequestBody ReleaseChangeDTO request) {
        releases.deleteRelease(request);
        return Result.success("删除版本成功");
    }

    /**
     * 扩大灰度比例或切换为全量发布。
     *
     * @param request 发布比例和版本修订号
     * @return 业务响应
     */
    @PostMapping("/expand")
    @SystemCheckPermission("plugin:appPackage:expand")
    public Result<Void> expandRollout(@Valid @RequestBody RolloutDTO request) {
        releases.expandRollout(request);
        return Result.success("已扩大发布范围");
    }

    /**
     * 检查更新。
     *
     * @param request 查询条件
     * @return 公开操作结果
     */
    @GetMapping("/checkUpdate")
    public ClientUpdateVO checkUpdate(@Valid ClientUpdateDTO request) {
        return releases.checkUpdate(request);
    }

    /**
     * 下载软件包。
     *
     * @param request 查询条件
     * @return 公开操作结果
     */
    @GetMapping("/download")
    public DownloadVO getDownload(@Valid DownloadDTO request) {
        return releases.getDownload(request);
    }
}
