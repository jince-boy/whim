package example.whim.organization;

import com.whim.plugin.sdk.PluginOperationRegistry;
import com.whim.plugin.sdk.WhimOrganizationService;
import com.whim.plugin.sdk.WhimPlugin;
import com.whim.plugin.sdk.model.vo.PluginDepartment;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 使用 Whim 组织服务的独立插件示例。
 */
public final class OrganizationDirectoryPlugin implements WhimPlugin {

    private final WhimOrganizationService organizationService;

    /**
     * 由插件的 Spring 上下文注入宿主公开的组织服务。
     *
     * @param organizationService 宿主提供的组织读取服务
     */
    public OrganizationDirectoryPlugin(WhimOrganizationService organizationService) {
        this.organizationService = organizationService;
    }

    /**
     * 注册组织目录页面使用的查询操作。
     *
     * @param registry 插件操作注册器
     */
    @Override
    public void start(PluginOperationRegistry registry) {
        registry.registerOperation("page", Void.class, PluginDepartment[].class,
                (context, input) -> organizationService.getDepartments(null, null)
                        .toArray(PluginDepartment[]::new));
    }

    /**
     * 本示例不持有需要手动释放的资源。
     */
    @Override
    public void stop() {
        // 组织服务由宿主管理，不由插件关闭。
    }
}
