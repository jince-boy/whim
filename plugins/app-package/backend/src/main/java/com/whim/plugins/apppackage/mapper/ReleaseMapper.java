package com.whim.plugins.apppackage.mapper;

import com.whim.plugin.sdk.PluginCallContext;
import com.whim.plugin.sdk.PluginStatement;
import com.whim.plugin.sdk.PluginValue;
import com.whim.plugins.apppackage.model.dto.ReleaseActionDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseAddDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseQueryDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseUpdateDTO;

import static com.whim.plugin.sdk.PluginValue.FILE_KEY;
import static com.whim.plugin.sdk.PluginValue.FILE_NAME;
import static com.whim.plugin.sdk.PluginValue.NEXT_REVISION;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 发行记录模板。所有变量均为参数引用，账号范围与附件归属由宿主追加。
 */
public final class ReleaseMapper {
    private static final String FILTER = " FROM plugin_app_package_release WHERE platform=? AND status LIKE ?"
            + " AND (version_name LIKE ? OR version_code LIKE ?)";
    private static final String ITEM = "SELECT id,platform,version_code,status,file_key,publish_time"
            + " FROM plugin_app_package_release WHERE id=? AND revision=? AND status";
    private static final String CURRENT = " FROM plugin_app_package_release WHERE platform=? AND status=?"
            + " ORDER BY version_code DESC LIMIT ?";
    private static final int PUBLISHED = 1;

    private final PluginCallContext context;

    /**
     * 将模板绑定到本次操作。
     *
     * @param context 当前操作的构建上下文
     */
    public ReleaseMapper(PluginCallContext context) {
        this.context = context;
    }

    /**
     * 按平台和状态分别统计记录。
     *
     * @param name 统计结果名称
     * @param platform 客户端平台
     * @param status 发行状态
     * @return 数量统计
     */
    public PluginStatement getCount(String name, PluginValue platform, int status) {
        return context.query(name, "SELECT COUNT(*) AS total FROM plugin_app_package_release WHERE platform=? AND status=?",
                platform, status);
    }

    /**
     * 统计匹配筛选条件的记录。
     *
     * @param query 列表请求
     * @return 筛选后总数
     */
    public PluginStatement getFilteredCount(ReleaseQueryDTO query) {
        return context.query("filtered", "SELECT COUNT(*) AS total" + FILTER,
                query.platform, query.status.contains(), query.keyword.contains(), query.keyword.contains());
    }

    /**
     * 按版本码倒序查询一页。
     *
     * @param query 列表请求
     * @return 可见记录
     */
    public PluginStatement getRows(ReleaseQueryDTO query) {
        return context.query("rows", "SELECT id,platform,version_name,version_code,minimum_version_code,"
                        + "release_notes,file_name,status,revision,publish_time" + FILTER + " ORDER BY version_code DESC LIMIT ?,?",
                query.platform, query.status.contains(), query.keyword.contains(), query.keyword.contains(),
                PluginValue.OFFSET, query.pageSize);
    }

    /**
     * 查找当前安装可分发的最高上架版本。
     *
     * @param platform 客户端平台
     * @return 后台摘要
     */
    public PluginStatement getCurrent(PluginValue platform) {
        return context.query("current", "SELECT id,version_name,version_code" + CURRENT, platform, PUBLISHED, 1)
                .requireAttachment();
    }

    /**
     * 为更新检查只读取允许公开的版本信息。
     *
     * @param platform 客户端平台
     * @return 当前公开版本
     */
    public PluginStatement getClientVersion(PluginValue platform) {
        return context.query("current", "SELECT version_name,version_code,minimum_version_code,release_notes" + CURRENT,
                platform, PUBLISHED, 1).requireAttachment();
    }

    /**
     * 绑定当前发行版的附件，实际文件由宿主读取。
     *
     * @param platform 客户端平台
     */
    public void getDownload(PluginValue platform) {
        context.query("current", "SELECT file_key,file_name" + CURRENT, platform, PUBLISHED, 1).requireAttachment();
    }

    /**
     * 检查同平台已有的同号或更高版本。
     *
     * @param draft 新增草稿
     * @return 匹配记录统计
     */
    public PluginStatement getConflicts(ReleaseAddDTO draft) {
        return context.query("duplicates", "SELECT COUNT(*) AS total FROM plugin_app_package_release"
                + " WHERE platform=? AND version_code>=?", draft.platform, draft.versionCode);
    }

    /**
     * 保存草稿和本次上传的附件引用。
     *
     * @param draft 草稿
     * @return 新增模板
     */
    public PluginStatement addDraft(ReleaseAddDTO draft) {
        return context.change("INSERT INTO plugin_app_package_release (platform,version_name,version_code,"
                        + "minimum_version_code,release_notes,file_key,file_name) VALUES (?,?,?,?,?,?,?)",
                draft.platform, draft.versionName, draft.versionCode, draft.minimumVersionCode, draft.releaseNotes,
                FILE_KEY, FILE_NAME);
    }

    /**
     * 按平台和版本码校验草稿身份，禁止借编辑更换目标或复用版本号。
     *
     * @param draft 编辑请求
     * @return 原草稿
     */
    public PluginStatement getDraft(ReleaseUpdateDTO draft) {
        return context.query("item", ITEM + "=? AND platform=? AND version_code=?",
                draft.id, draft.revision, 0, draft.platform, draft.versionCode);
    }

    /**
     * 声明草稿变更，更换附件时同步清除历史外链。
     *
     * @param draft 编辑请求
     * @param replaceFile 是否替换附件
     * @return 编辑模板
     */
    public PluginStatement updateDraft(ReleaseUpdateDTO draft, boolean replaceFile) {
        String update = "UPDATE plugin_app_package_release SET version_name=?,minimum_version_code=?,release_notes=?,revision=?";
        String where = " WHERE id=? AND revision=? AND status=?";
        if (replaceFile) {
            return context.change(update + ",file_key=?,file_name=?,download_url=?" + where, draft.versionName,
                    draft.minimumVersionCode, draft.releaseNotes, NEXT_REVISION, FILE_KEY, FILE_NAME, null, draft.id, draft.revision, 0);
        }
        return context.change(update + where, draft.versionName, draft.minimumVersionCode, draft.releaseNotes,
                NEXT_REVISION, draft.id, draft.revision, 0);
    }

    /**
     * 查询尚未上架或已下架的版本。
     *
     * @param request 状态变更请求
     * @return 目标记录
     */
    public PluginStatement getUnpublished(ReleaseActionDTO request) {
        return context.query("item", ITEM + "<>?", request.id, request.revision, PUBLISHED);
    }

    /**
     * 声明上架状态变更。
     *
     * @param request 上架请求
     * @param first 是否首次上架
     * @return 上架模板
     */
    public PluginStatement publish(ReleaseActionDTO request, boolean first) {
        String update = "UPDATE plugin_app_package_release SET status=?,revision=?";
        String where = " WHERE id=? AND revision=? AND status<>?";
        if (first) {
            return context.change(update + ",publish_time=?" + where, PUBLISHED, NEXT_REVISION, PluginValue.NOW,
                    request.id, request.revision, PUBLISHED);
        }
        return context.change(update + where, PUBLISHED, NEXT_REVISION, request.id, request.revision, PUBLISHED);
    }

    /**
     * 只允许下架当前已发布的记录。
     *
     * @param request 下架请求
     */
    public void withdraw(ReleaseActionDTO request) {
        context.change("UPDATE plugin_app_package_release SET status=?,revision=? WHERE id=? AND revision=? AND status=?",
                2, NEXT_REVISION, request.id, request.revision, PUBLISHED);
    }

    /**
     * 逻辑删除草稿或已下架记录。
     *
     * @param request 删除请求
     */
    public void deleteRelease(ReleaseActionDTO request) {
        context.change("UPDATE plugin_app_package_release SET deleted=id WHERE id=? AND revision=? AND status<>?",
                request.id, request.revision, PUBLISHED);
    }
}
