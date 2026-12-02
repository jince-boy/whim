package com.whim.controller.plugin;

import com.whim.log.annotation.Log;
import com.whim.log.enums.LogType;
import com.whim.mybatisplus.model.dto.PageQueryDTO;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.plugin.model.vo.InstalledPluginDetailVO;
import com.whim.plugin.model.vo.InstalledPluginVO;
import com.whim.plugin.model.vo.PluginMarketVO;
import com.whim.plugin.service.IInstalledPluginService;
import com.whim.plugin.service.impl.PluginMarketService;
import com.whim.satoken.annotation.SystemCheckPermission;
import com.whim.web.model.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 系统管理员的本地插件安装和查询接口。
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/system/plugin")
public class InstalledPluginController {
    private final IInstalledPluginService pluginService;
    private final PluginMarketService marketService;

    /**
     * 查询插件市场清单及各版本在当前部署的安装状态。
     *
     * @return 配置的仓库地址和可浏览的插件版本
     */
    @GetMapping("/market")
    @SystemCheckPermission("system:plugin:page")
    public Result<PluginMarketVO> getPluginMarket() {
        return Result.success("插件市场查询成功", marketService.getPluginMarket());
    }

    /**
     * 分页查询本机所属部署的已安装插件版本。
     *
     * @param query 分页参数
     * @return 已安装插件分页
     */
    @GetMapping("/page")
    @SystemCheckPermission("system:plugin:page")
    public Result<PageDataVO<InstalledPluginVO>> getInstalledPluginPage(@Valid PageQueryDTO query) {
        return Result.success("插件列表查询成功", pluginService.getInstalledPluginPage(query));
    }

    /**
     * 查询安装元数据及清单。
     *
     * @param id 安装记录主键
     * @return 插件详情
     */
    @GetMapping("/detail")
    @SystemCheckPermission("system:plugin:detail")
    public Result<InstalledPluginDetailVO> getInstalledPluginById(@RequestParam Long id) {
        return Result.success("插件详情查询成功", pluginService.getInstalledPluginById(id));
    }

    /**
     * 校验并保存本地上传的插件包。
     *
     * @param file 原始插件 ZIP 文件
     * @return 安装记录主键
     */
    @PostMapping(value = "/install", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @SystemCheckPermission("system:plugin:install")
    @Log(title = "本地安装插件", type = LogType.INSERT, excludeFields = "file")
    public Result<String> installPlugin(@RequestParam(name = "file", required = false) MultipartFile file) {
        return Result.success("插件安装成功", pluginService.installPlugin(file).toString());
    }
}
