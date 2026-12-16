package com.whim.plugins.apppackage;

import com.whim.plugin.sdk.PluginOperationRegistry;
import com.whim.plugin.sdk.WhimPlugin;
import com.whim.plugins.apppackage.model.dto.ClientVersionDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseActionDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseAddDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseQueryDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseUpdateDTO;
import com.whim.plugins.apppackage.model.vo.ReleasePageVO;
import com.whim.plugins.apppackage.service.PlatformService;
import com.whim.plugins.apppackage.service.ReleaseService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Import;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 软件包管理插件入口，所有数据访问都通过宿主审核的 Mapper。
 */
@Import({PlatformService.class, ReleaseService.class})
@RequiredArgsConstructor
public final class AppPackagePlugin implements WhimPlugin {
    private final ReleaseService releases;

    /**
     * 按清单逐项注册版本维护和客户端公开操作。
     *
     * @param registry 宿主操作注册器
     */
    @Override
    public void start(PluginOperationRegistry registry) {
        registry.registerOperation("page", ReleaseQueryDTO.class, ReleasePageVO.class, releases::getReleasePage);
        registry.registerCommand("add", ReleaseAddDTO.class, releases::saveDraft);
        registry.registerCommand("update", ReleaseUpdateDTO.class, releases::saveDraft);
        registry.registerCommand("publish", ReleaseActionDTO.class, releases::changeRelease);
        registry.registerCommand("withdraw", ReleaseActionDTO.class, releases::changeRelease);
        registry.registerCommand("delete", ReleaseActionDTO.class, releases::changeRelease);
        registry.registerQuery("checkUpdate", ClientVersionDTO.class, releases::checkUpdate);
        registry.registerQuery("download", ClientVersionDTO.class, releases::getDownload);
    }
}
