package com.whim.plugins.apppackage.mapper;

import com.whim.plugin.sdk.PluginCallContext;
import com.whim.plugin.sdk.PluginStatement;
import com.whim.plugin.sdk.PluginValue;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 平台发布上限的参数模板。
 */
public final class PlatformMapper {
    private final PluginCallContext context;

    /**
     * 将模板绑定到本次操作。
     *
     * @param context 当前操作的构建上下文
     */
    public PlatformMapper(PluginCallContext context) {
        this.context = context;
    }

    /**
     * 读取平台的历史发布上限。
     *
     * @param platform 所属平台
     * @param withId 是否同时读取变更所需的主键
     * @return 上限记录
     */
    public PluginStatement getCeiling(PluginValue platform, boolean withId) {
        String sql = withId
                ? "SELECT id,last_code FROM plugin_app_package_platform WHERE platform=?"
                : "SELECT last_code FROM plugin_app_package_platform WHERE platform=?";
        return context.query("ceiling", sql, platform);
    }

    /**
     * 使用旧上限做并发校验，避免覆盖其他发布结果。
     *
     * @param ceiling 平台上限记录
     * @param version 待发布版本码
     * @return 更新模板
     */
    public PluginStatement updateCeiling(PluginStatement ceiling, PluginValue version) {
        return context.change("UPDATE plugin_app_package_platform SET last_code=? WHERE id=? AND last_code=?",
                version, ceiling.column("id"), ceiling.column("last_code"));
    }
}
