package com.whim.plugins.apppackage;

import com.whim.plugin.sdk.PluginOperationRegistry;
import com.whim.plugin.sdk.WhimPlugin;
import com.whim.plugins.apppackage.model.dto.ClientVersionDTO;
import com.whim.plugins.apppackage.model.dto.PlatformDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseActionDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseAddDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseQueryDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseUpdateDTO;
import com.whim.plugins.apppackage.service.ReleaseService;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 软件包管理的构建入口，独立注册后台动作和公开接口。
 */
public final class AppPackagePlugin implements WhimPlugin {
    private final ReleaseService releases = new ReleaseService();

    /**
     * 将操作码关联到请求模型和业务方法。
     *
     * @param registry 开发 SDK 的操作注册表
     */
    @Override
    public void start(PluginOperationRegistry registry) {
        registry.registerOperation("page", ReleaseQueryDTO::new, releases::getReleasePage);
        registry.registerCommand("add", ReleaseAddDTO::new, releases::addDraft);
        registry.registerCommand("update", ReleaseUpdateDTO::new, releases::updateDraft);
        registry.registerCommand("publish", ReleaseActionDTO::new, releases::publishRelease);
        registry.registerCommand("withdraw", ReleaseActionDTO::new, releases::withdrawRelease);
        registry.registerCommand("delete", ReleaseActionDTO::new, releases::deleteRelease);
        registry.registerQuery("checkUpdate", "检查客户端更新", ClientVersionDTO::new, releases::checkUpdate);
        registry.registerDownload("download", "下载当前发行版", PlatformDTO::new, releases::getDownload);
    }
}
