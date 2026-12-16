package com.whim.plugins.apppackage.model.dto;

import com.whim.plugin.sdk.PluginField;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 编辑草稿时一并提交原记录主键和修订号。
 */
public final class ReleaseUpdateDTO extends ReleaseAddDTO {
    public final PluginField id = integer("id", "记录");
    public final PluginField revision = integer("revision", "修订号").range(0, Integer.MAX_VALUE - 1);
}
