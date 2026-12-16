package com.whim.plugins.apppackage.model.dto;

import com.whim.plugin.sdk.PluginField;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 当前平台内的版本筛选和分页请求。
 */
public final class ReleaseQueryDTO extends PlatformDTO {
    public final PluginField keyword = text("keyword", "版本名称或版本码", 40).optional();
    public final PluginField status = integer("status", "状态").range(0, 2).optional();
    public final PluginField pageNum = integer("pageNum", "页码").range(1, 100001).optional().initial(1);
    public final PluginField pageSize = integer("pageSize", "每页数量").range(1, 100).optional().initial(10);
}
