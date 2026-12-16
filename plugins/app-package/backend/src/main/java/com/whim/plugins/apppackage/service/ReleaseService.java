package com.whim.plugins.apppackage.service;

import com.whim.plugin.sdk.PluginCallContext;
import com.whim.plugin.sdk.PluginCondition;
import com.whim.plugin.sdk.PluginStatement;
import com.whim.plugin.sdk.PluginValue;
import com.whim.plugins.apppackage.mapper.PlatformMapper;
import com.whim.plugins.apppackage.mapper.ReleaseMapper;
import com.whim.plugins.apppackage.model.dto.ClientVersionDTO;
import com.whim.plugins.apppackage.model.dto.PlatformDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseActionDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseAddDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseQueryDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseUpdateDTO;
import com.whim.plugins.apppackage.model.vo.ClientUpdateVO;
import com.whim.plugins.apppackage.model.vo.ReleasePageVO;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 软件包发布规则。Java 方法在开发时构建操作，涉及真实记录的判断由宿主在事务中执行。
 */
public final class ReleaseService {
    private static final String STALE = "版本已变化、无权操作或缺少本版附件，请刷新后重试";
    private static final String INVALID_MINIMUM = "最低支持版本码不能高于当前版本码";

    /**
     * 汇总平台各状态数量，并单独按筛选条件分页。
     *
     * @param context 当前操作上下文
     * @param query 筛选及分页字段
     * @return 平台摘要和版本列表
     */
    public ReleasePageVO getReleasePage(PluginCallContext context, ReleaseQueryDTO query) {
        ReleaseMapper releases = new ReleaseMapper(context);
        PluginStatement drafts = releases.getCount("drafts", query.platform, 0);
        PluginStatement published = releases.getCount("published", query.platform, 1);
        PluginStatement withdrawn = releases.getCount("withdrawn", query.platform, 2);
        PluginStatement current = releases.getCurrent(query.platform);
        PluginStatement filtered = releases.getFilteredCount(query);
        return new ReleasePageVO(releases.getRows(query), filtered, drafts, published, withdrawn, current);
    }

    /**
     * 新增带有安装包的草稿。
     *
     * @param context 当前操作上下文
     * @param draft 待保存版本
     */
    public void addDraft(PluginCallContext context, ReleaseAddDTO draft) {
        context.acceptFile(false);
        ReleaseMapper releases = new ReleaseMapper(context);
        // 删除历史版本不能释放已发布过的版本码。
        PluginStatement ceiling = new PlatformMapper(context).getCeiling(draft.platform, false);
        ceiling.require(draft.versionCode.greaterThan(ceiling.column("last_code")), "版本码必须高于历史发布版本");
        PluginStatement conflicts = releases.getConflicts(draft);
        conflicts.require(conflicts.column("total").equalTo(0), "版本码必须高于已有版本");
        releases.addDraft(draft).require(draft.minimumVersionCode.atMost(draft.versionCode), INVALID_MINIMUM);
    }

    /**
     * 编辑草稿，保留或替换本次安装的附件。
     *
     * @param context 当前操作上下文
     * @param draft 编辑字段和原始修订号
     */
    public void updateDraft(PluginCallContext context, ReleaseUpdateDTO draft) {
        context.acceptFile(true);
        ReleaseMapper releases = new ReleaseMapper(context);
        PluginStatement previous = releases.getDraft(draft);
        previous.require(previous.column("id").equalTo(draft.id), STALE);
        // 上传键只能来自宿主，两个分支只有一个能在当前请求中写入。
        PluginCondition valid = draft.minimumVersionCode.atMost(draft.versionCode);
        releases.updateDraft(draft, true).when(PluginValue.FILE_KEY.notEqualTo(null)).require(valid, INVALID_MINIMUM);
        releases.updateDraft(draft, false).when(PluginValue.FILE_KEY.equalTo(null)).require(valid, INVALID_MINIMUM);
    }

    /**
     * 上架并在同一事务中维护平台发布上限。
     *
     * @param context 当前操作上下文
     * @param request 目标版本及修订号
     */
    public void publishRelease(PluginCallContext context, ReleaseActionDTO request) {
        context.requireDownload();
        ReleaseMapper releases = new ReleaseMapper(context);
        PluginStatement item = releases.getUnpublished(request);
        item.require(item.column("id").equalTo(request.id), STALE).requireAttachment();

        PlatformMapper platforms = new PlatformMapper(context);
        PluginStatement ceiling = platforms.getCeiling(item.column("platform"), true);
        ceiling.require(ceiling.column("id").notEqualTo(null), "该平台尚未初始化");
        PluginValue version = item.column("version_code");
        platforms.updateCeiling(ceiling, version).when(version.greaterThan(ceiling.column("last_code")));

        // 重新上架保留首次发布时间。
        PluginValue published = item.column("publish_time");
        releases.publish(request, true).when(published.equalTo(null));
        releases.publish(request, false).when(published.notEqualTo(null));
    }

    /**
     * 撤回当前版本，公开查询将重新选取可用版本。
     *
     * @param context 当前操作上下文
     * @param request 目标版本及修订号
     */
    public void withdrawRelease(PluginCallContext context, ReleaseActionDTO request) {
        new ReleaseMapper(context).withdraw(request);
    }

    /**
     * 删除非上架记录，授权后由宿主回收关联文件。
     *
     * @param context 当前操作上下文
     * @param request 目标版本及修订号
     */
    public void deleteRelease(PluginCallContext context, ReleaseActionDTO request) {
        context.requireUpload();
        ReleaseMapper releases = new ReleaseMapper(context);
        PluginStatement item = releases.getUnpublished(request);
        item.require(item.column("id").equalTo(request.id), STALE);
        releases.deleteRelease(request);
    }

    /**
     * 比较当前版本及最低支持版本，分别判断是否可更新和是否强制更新。
     *
     * @param context 当前操作上下文
     * @param client 客户端平台及版本码
     * @return 客户端更新信息
     */
    public ClientUpdateVO checkUpdate(PluginCallContext context, ClientVersionDTO client) {
        context.requireDownload();
        PluginStatement current = new ReleaseMapper(context).getClientVersion(client.platform);
        PluginCondition available = client.versionCode.lessThan(current.column("version_code"));
        PluginCondition forced = client.versionCode.lessThan(current.column("minimum_version_code"));
        return new ClientUpdateVO(current, available, forced);
    }

    /**
     * 按客户端平台查询当前可分发的附件。
     *
     * @param context 当前操作上下文
     * @param client 目标平台
     */
    public void getDownload(PluginCallContext context, PlatformDTO client) {
        new ReleaseMapper(context).getDownload(client.platform);
    }
}
