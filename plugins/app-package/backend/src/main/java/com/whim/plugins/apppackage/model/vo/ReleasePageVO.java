package com.whim.plugins.apppackage.model.vo;

import com.whim.plugin.sdk.PluginResult;
import com.whim.plugin.sdk.PluginStatement;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 列表筛选结果及不受关键词过滤的平台统计。
 */
public final class ReleasePageVO extends PluginResult {

    /**
     * 绑定当前页、筛选总数及平台发行信息。
     *
     * @param rows 当前页记录
     * @param filtered 筛选后的记录数
     * @param drafts 草稿统计
     * @param published 上架统计
     * @param withdrawn 下架统计
     * @param current 当前可用发行版
     */
    public ReleasePageVO(PluginStatement rows, PluginStatement filtered, PluginStatement drafts,
                         PluginStatement published, PluginStatement withdrawn, PluginStatement current) {
        addField("data", rows.rows());
        addField("total", filtered.column("total"));
        addField("drafts", drafts.column("total"));
        addField("published", published.column("total"));
        addField("withdrawn", withdrawn.column("total"));
        addField("currentId", current.column("id"));
        addField("currentName", current.column("version_name"));
        addField("currentCode", current.column("version_code"));
    }
}
