package com.whim.plugins.apppackage.model.dto;

import com.whim.plugin.sdk.PluginField;
import com.whim.plugin.sdk.PluginRequest;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 上架、下架及删除时的目标版本与并发校验条件。
 */
public final class ReleaseActionDTO extends PluginRequest {
    public final PluginField id = integer("id", "记录");
    public final PluginField revision = integer("revision", "修订号").range(0, Integer.MAX_VALUE - 1);
}
