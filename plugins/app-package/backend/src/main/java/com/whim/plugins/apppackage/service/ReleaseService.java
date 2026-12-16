package com.whim.plugins.apppackage.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.plugin.sdk.PluginCallContext;
import com.whim.plugin.sdk.PluginCapability;
import com.whim.plugins.apppackage.mapper.ReleaseMapper;
import com.whim.plugins.apppackage.model.dto.ClientVersionDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseActionDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseAddDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseQueryDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseUpdateDTO;
import com.whim.plugins.apppackage.model.entity.Platform;
import com.whim.plugins.apppackage.model.entity.Release;
import com.whim.plugins.apppackage.model.vo.ClientUpdateVO;
import com.whim.plugins.apppackage.model.vo.DownloadVO;
import com.whim.plugins.apppackage.model.vo.ReleasePageVO;
import com.whim.plugins.apppackage.model.vo.ReleaseSummaryVO;
import com.whim.plugins.apppackage.model.vo.ReleaseVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 发行版维护、历史版本约束和客户端分发。
 */
@RequiredArgsConstructor
public class ReleaseService extends ServiceImpl<ReleaseMapper, Release> {
    private static final Map<String, Set<String>> EXTENSIONS = Map.of(
            "HARMONY", Set.of(".app", ".hap"),
            "IOS", Set.of(".ipa"),
            "ANDROID", Set.of(".apk"),
            "WINDOWS", Set.of(".exe", ".msi", ".msix", ".msixbundle", ".appx", ".appxbundle", ".zip"));
    private final PlatformService platforms;

    /**
     * 查询当前平台可见版本及其独立汇总，筛选条件不影响汇总。
     *
     * @param context 当前授权
     * @param query 平台、搜索条件及分页
     * @return 当前页及汇总
     */
    public ReleasePageVO getReleasePage(PluginCallContext context, ReleaseQueryDTO query) {
        String platform = query.getPlatform();
        String keyword = query.getKeyword() == null ? "" : query.getKeyword().strip();
        Page<Release> page = lambdaQuery().eq(Release::getPlatform, platform)
                .eq(query.getStatus() != null, Release::getStatus, query.getStatus())
                .and(!keyword.isEmpty(), filter -> filter.like(Release::getVersionName, keyword)
                        .or().like(Release::getVersionCode, keyword))
                .orderByDesc(Release::getVersionCode)
                .page(new Page<>(query.getPageNum(), query.getPageSize()));
        ReleaseSummaryVO summary = new ReleaseSummaryVO();
        summary.setDrafts(getCountByStatus(platform, 0));
        summary.setPublished(getCountByStatus(platform, 1));
        summary.setWithdrawn(getCountByStatus(platform, 2));
        summary.setTotal(summary.getDrafts() + summary.getPublished() + summary.getWithdrawn());
        Release current = getCurrentRelease(context, platform);
        if (current != null) {
            summary.setCurrentCode(current.getVersionCode());
            summary.setCurrentName(current.getVersionName());
        }
        ReleasePageVO result = new ReleasePageVO();
        result.setSummary(summary);
        result.setCurrentPage(Math.toIntExact(page.getCurrent()));
        result.setPages(Math.toIntExact(page.getPages()));
        result.setTotal(Math.toIntExact(page.getTotal()));
        result.setSize(Math.toIntExact(page.getSize()));
        result.setData(page.getRecords().stream().map(release -> {
            ReleaseVO item = new ReleaseVO();
            BeanUtils.copyProperties(release, item);
            item.setCurrentRelease(current != null && current.getId().equals(release.getId()));
            return item;
        }).toList());
        return result;
    }

    /**
     * 按当前平台和状态统计版本。
     *
     * @param platform 平台编码
     * @param status 版本状态
     * @return 可见记录数
     */
    private int getCountByStatus(String platform, int status) {
        return Math.toIntExact(lambdaQuery().eq(Release::getPlatform, platform).eq(Release::getStatus, status).count());
    }

    /**
     * 校验平台、版本范围和交付方式，草稿修改必须匹配原平台、版本码和修订号。
     *
     * @param context 当前操作与宿主附件
     * @param draft 版本草稿
     */
    public void saveDraft(PluginCallContext context, ReleaseAddDTO draft) {
        Set<String> extensions = EXTENSIONS.get(draft.getPlatform());
        if (extensions == null) {
            throw new IllegalArgumentException("不支持的客户端平台");
        }
        if (draft.getMinimumVersionCode() > draft.getVersionCode()) {
            throw new IllegalArgumentException("最低支持版本码不能高于当前版本码");
        }
        String fileName = context.getUploadName();
        String link = draft.getDownloadUrl();
        switch (draft.getDelivery()) {
            case "LINK" -> {
                if (fileName != null || link == null || link.isBlank()) {
                    throw new IllegalArgumentException("外链分发须提供一个下载地址且不能同时上传文件");
                }
                try {
                    URI uri = new URI(link.strip());
                    if (uri.getHost() == null || uri.getRawUserInfo() != null
                            || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
                        throw new IllegalArgumentException("请输入不含账号信息的 HTTP 或 HTTPS 下载链接");
                    }
                } catch (URISyntaxException exception) {
                    throw new IllegalArgumentException("下载链接格式不正确", exception);
                }
            }
            case "FILE" -> {
                if (!context.isCapabilityGranted(PluginCapability.PLUGIN_FILES) || fileName == null || link != null) {
                    throw new IllegalArgumentException("请确认已授权附件并仅选择一个安装文件");
                }
                int separator = fileName.lastIndexOf('.');
                if (separator < 1 || !extensions.contains(fileName.substring(separator).toLowerCase(Locale.ROOT))) {
                    throw new IllegalArgumentException("安装文件与平台不匹配，请选择 " + String.join("、", extensions));
                }
            }
            case "KEEP" -> {
                // 保留已有文件不要求重新上传，是否仍有附件在写入锁内校验。
                if (!(draft instanceof ReleaseUpdateDTO) || fileName != null || link != null) {
                    throw new IllegalArgumentException("只有编辑草稿时可以保留已有安装文件");
                }
            }
            default -> throw new IllegalArgumentException("不支持的分发方式");
        }
        if (draft instanceof ReleaseUpdateDTO edit) {
            Release previous = getById(edit.getId());
            if (previous == null || previous.getStatus() != 0 || !previous.getRevision().equals(edit.getRevision())
                    || !previous.getPlatform().equals(draft.getPlatform()) || previous.getVersionCode() != draft.getVersionCode()
                    || "KEEP".equals(edit.getDelivery()) && previous.getFileKey() == null) {
                throw new IllegalArgumentException("草稿已变化或缺少原附件，请刷新后重试");
            }
            boolean replace = !"KEEP".equals(edit.getDelivery());
            boolean changed = lambdaUpdate().eq(Release::getId, edit.getId()).eq(Release::getRevision, edit.getRevision())
                    .eq(Release::getStatus, 0)
                    .set(Release::getVersionName, edit.getVersionName().strip())
                    .set(Release::getMinimumVersionCode, edit.getMinimumVersionCode())
                    .set(Release::getReleaseNotes, edit.getReleaseNotes().strip())
                    .set(Release::getDownloadUrl, link == null ? null : link.strip())
                    .set(replace, Release::getFileKey, context.getUploadKey())
                    .set(replace, Release::getFileName, fileName)
                    .set(Release::getRevision, Math.incrementExact(edit.getRevision())).update();
            if (!changed) {
                throw new IllegalArgumentException("草稿已变化，请刷新后重试");
            }
            return;
        }
        // 已发布的版本即使下架、删除，也不能被较低版本号覆盖。
        if (platforms.getPlatform(draft.getPlatform()).getLastCode() >= draft.getVersionCode()
                || lambdaQuery().eq(Release::getPlatform, draft.getPlatform())
                        .ge(Release::getVersionCode, draft.getVersionCode()).count() > 0) {
            throw new IllegalArgumentException("版本码必须高于已有版本和历史发布版本");
        }
        Release release = new Release();
        BeanUtils.copyProperties(draft, release);
        release.setVersionName(draft.getVersionName().strip());
        release.setReleaseNotes(draft.getReleaseNotes().strip());
        release.setDownloadUrl(link == null ? null : link.strip());
        release.setFileName(fileName);
        release.setFileKey(context.getUploadKey());
        if (!save(release)) {
            throw new IllegalArgumentException("保存草稿失败");
        }
    }

    /**
     * 在宿主同一事务内检查修订号、切换状态并维护历史发布上限。
     *
     * @param context 已授权操作
     * @param action 版本主键和修订号
     */
    public void changeRelease(PluginCallContext context, ReleaseActionDTO action) {
        Release release = getById(action.getId());
        if (release == null || !Objects.equals(action.getRevision(), release.getRevision())) {
            throw new IllegalArgumentException("版本已变化或无权访问，请刷新后重试");
        }
        boolean publish = "publish".equals(context.getOperation());
        if ("delete".equals(context.getOperation())) {
            if (release.getStatus() == 1) {
                throw new IllegalArgumentException("请先下架再删除版本");
            }
            if (!remove(Wrappers.<Release>lambdaQuery().eq(Release::getId, action.getId())
                    .eq(Release::getRevision, action.getRevision()).ne(Release::getStatus, 1))) {
                throw new IllegalArgumentException("版本已变化，无法删除");
            }
            return;
        }
        if (publish == (release.getStatus() == 1)) {
            throw new IllegalArgumentException("版本状态已变化，请刷新后重试");
        }
        if (publish) {
            if (release.getFileKey() != null && !context.isCapabilityGranted(PluginCapability.PLUGIN_FILES)) {
                throw new IllegalArgumentException("请先授权附件分发");
            }
            Platform platform = platforms.getPlatform(release.getPlatform());
            if (release.getVersionCode() > platform.getLastCode() && !platforms.lambdaUpdate()
                    .eq(Platform::getId, platform.getId()).eq(Platform::getLastCode, platform.getLastCode())
                    .set(Platform::getLastCode, release.getVersionCode()).update()) {
                throw new IllegalArgumentException("当前平台的发布版本已变化");
            }
        }
        boolean changed = lambdaUpdate().eq(Release::getId, action.getId()).eq(Release::getRevision, action.getRevision())
                .eq(Release::getStatus, release.getStatus())
                .set(Release::getStatus, publish ? 1 : 2)
                .set(Release::getRevision, Math.incrementExact(action.getRevision()))
                .set(publish && release.getPublishTime() == null, Release::getPublishTime,
                        LocalDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")))
                .update();
        if (!changed) {
            throw new IllegalArgumentException("版本状态已变化，请刷新后重试");
        }
    }

    /**
     * 选择可交付的最高上架版本，撤销文件授权后仅允许外链。
     *
     * @param context 运行授权
     * @param platform 平台编码
     * @return 当前可发布的版本，无可用版本时为空
     */
    private Release getCurrentRelease(PluginCallContext context, String platform) {
        if (!EXTENSIONS.containsKey(platform)) {
            throw new IllegalArgumentException("不支持的客户端平台");
        }
        LambdaQueryChainWrapper<Release> query = lambdaQuery();
        // 公开查询不接收附件键，下载操作不读取版本说明。宿主仍会独立核对投影和发布状态。
        switch (context.getOperation()) {
            case "checkUpdate" -> query.select(Release::getVersionName, Release::getVersionCode,
                    Release::getMinimumVersionCode, Release::getReleaseNotes, Release::getDownloadUrl);
            case "download" -> query.select(Release::getId, Release::getFileKey, Release::getFileName, Release::getDownloadUrl);
            default -> query.select(Release::getId, Release::getVersionName, Release::getVersionCode)
                    .isNull(!context.isCapabilityGranted(PluginCapability.PLUGIN_FILES), Release::getFileKey);
        }
        return query.eq(Release::getPlatform, platform).eq(Release::getStatus, 1)
                .orderByDesc(Release::getVersionCode).page(new Page<Release>(1, 1, false))
                .getRecords().stream().findFirst().orElse(null);
    }

    /**
     * 比较客户端版本和最低支持版本，只有可更新时提供下载地址。
     *
     * @param context 当前公开操作
     * @param client 客户端版本
     * @return 客户端更新信息
     */
    public ClientUpdateVO checkUpdate(PluginCallContext context, ClientVersionDTO client) {
        if (client.getVersionCode() == null) {
            throw new IllegalArgumentException("缺少客户端版本码");
        }
        Release current = getCurrentRelease(context, client.getPlatform());
        ClientUpdateVO result = new ClientUpdateVO();
        if (current != null) {
            result.setVersionName(current.getVersionName());
            result.setVersionCode(current.getVersionCode());
            result.setMinimumVersionCode(current.getMinimumVersionCode());
            result.setReleaseNotes(current.getReleaseNotes());
            result.setUpdateAvailable(client.getVersionCode() < current.getVersionCode());
            result.setForceUpdate(client.getVersionCode() < current.getMinimumVersionCode());
            if (result.isUpdateAvailable()) {
                result.setDownloadUrl(current.getDownloadUrl() != null ? current.getDownloadUrl()
                        : "download?pluginId=appPackage&operation=download&platform=" + client.getPlatform());
            }
        }
        return result;
    }

    /**
     * 返回当前已上架的安装文件或外链，仅供宿主下载接口使用。
     *
     * @param context 当前公开操作
     * @param client 客户端平台
     * @return 交付地址或空值
     */
    public DownloadVO getDownload(PluginCallContext context, ClientVersionDTO client) {
        Release current = getCurrentRelease(context, client.getPlatform());
        return current == null ? null : new DownloadVO(current.getFileKey(), current.getFileName(), current.getDownloadUrl());
    }
}
