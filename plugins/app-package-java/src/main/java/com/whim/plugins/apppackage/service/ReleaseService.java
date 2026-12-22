package com.whim.plugins.apppackage.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.ServiceException;
import com.whim.mybatisplus.annotation.DataPermission;
import com.whim.mybatisplus.annotation.DataPermissionTable;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.mybatisplus.permission.DataPermissionContext;
import com.whim.plugins.apppackage.mapper.AppReleaseMapper;
import com.whim.plugins.apppackage.model.dto.ClientUpdateDTO;
import com.whim.plugins.apppackage.model.dto.DownloadDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseAddDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseAttachmentDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseChangeDTO;
import com.whim.plugins.apppackage.model.dto.ReleasePageDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseUpdateDTO;
import com.whim.plugins.apppackage.model.entity.AppRelease;
import com.whim.plugins.apppackage.model.vo.ClientUpdateVO;
import com.whim.plugins.apppackage.model.vo.DownloadVO;
import com.whim.plugins.apppackage.model.vo.ReleaseVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 按当前操作的数据范围维护软件包及其发布状态。
 */
@Service
@RequiredArgsConstructor
public class ReleaseService extends ServiceImpl<AppReleaseMapper, AppRelease> {
    private static final Map<String, Set<String>> EXTENSIONS = Map.of(
            "ANDROID", Set.of("apk"), "HARMONY", Set.of("app", "hap"), "IOS", Set.of("ipa"),
            "WINDOWS", Set.of("exe", "msi", "msix", "msixbundle", "appx", "appxbundle", "zip"));
    private final AuthenticationContext authentication;

    /**
     * 查询当前操作可见的软件包，不返回附件标识。
     *
     * @param query 筛选与分页条件
     * @return 版本分页
     */
    @DataPermission(permission = "plugin:appPackage:page", tables = @DataPermissionTable(name = "app_release"))
    public PageDataVO<ReleaseVO> getReleasePage(ReleasePageDTO query) {
        return new PageDataVO<>(lambdaQuery().eq(query.getPlatform() != null, AppRelease::getPlatform, query.getPlatform())
                .eq(query.getStatus() != null, AppRelease::getStatus, query.getStatus())
                .like(StringUtils.hasText(query.getVersionName()), AppRelease::getVersionName, query.getVersionName())
                .orderByDesc(AppRelease::getId).page(query.getPage())
                .convert(item -> {
                    ReleaseVO visible = new ReleaseVO();
                    BeanUtils.copyProperties(item, visible);
                    return visible;
                }));
    }

    /**
     * 创建当前用户所属部门的草稿。
     *
     * @param request 首次上传信息
     * @return 新版主键
     */
    @DataPermission(permission = "plugin:appPackage:add", tables = @DataPermissionTable(name = "app_release"))
    public Long addRelease(ReleaseAddDTO request) {
        Long department = authentication.getCurrentUserInfo().getDeptId();
        DataPermissionContext.checkOwnership("app_release", authentication.getUserId(), department);
        AppRelease release = new AppRelease();
        BeanUtils.copyProperties(request, release);
        release.setDeptId(department);
        release.setStatus("DRAFT");
        release.setRevision(0);
        if (request.getAttachment() == null) {
            throw new IllegalArgumentException("新增版本必须上传安装文件");
        }
        validateDraft(release, request.getAttachment(), request.getPlatform(), request.getVersionCode());
        if (!save(release)) {
            throw new ServiceException("创建草稿失败");
        }
        return release.getId();
    }

    /**
     * 校验草稿当前状态并可选替换附件，平台与版本码始终沿用原值。
     *
     * @param request 草稿变更
     */
    @Transactional
    @DataPermission(permission = "plugin:appPackage:update", tables = @DataPermissionTable(name = "app_release"))
    public void updateRelease(ReleaseUpdateDTO request) {
        AppRelease current = getById(request.getId());
        if (current == null || !"DRAFT".equals(current.getStatus()) || !request.getRevision().equals(current.getRevision())) {
            throw new IllegalArgumentException("草稿不可见或已变更，请刷新列表");
        }
        AppRelease change = new AppRelease();
        BeanUtils.copyProperties(request, change);
        validateDraft(change, request.getAttachment(), current.getPlatform(), current.getVersionCode());
        // 乐观锁防止在读取草稿后覆盖已上架的版本。
        if (!updateById(change)) {
            throw new ServiceException("草稿已变更，请刷新后重试");
        }
    }

    /**
     * 校验版本范围并按平台匹配真实文件名。
     *
     * @param change 待写入数据
     * @param file 本次宿主附件
     * @param platform 既定平台
     * @param versionCode 既定版本码
     */
    private void validateDraft(AppRelease change, ReleaseAttachmentDTO file, String platform, int versionCode) {
        if (change.getMinimumVersionCode() > versionCode) {
            throw new IllegalArgumentException("最低支持版本码不能超过当前版本码");
        }
        if (file != null) {
            String extension = StringUtils.getFilenameExtension(file.getFileName());
            if (extension == null || !EXTENSIONS.get(platform).contains(extension.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("安装文件的扩展名与所选平台不匹配");
            }
            change.setFileName(file.getFileName());
            change.setFileKey(file.getFileKey());
            change.setFileSize(file.getFileSize());
        }
    }

    /**
     * 上架草稿或重新上架已下架的版本。
     *
     * @param request 版本标识及修订号
     * @return 本次上架的记录
     */
    @DataPermission(permission = "plugin:appPackage:publish", tables = @DataPermissionTable(name = "app_release"))
    public AppRelease publishRelease(ReleaseChangeDTO request) {
        AppRelease release = getReleaseByRevision(request);
        if (!Set.of("DRAFT", "WITHDRAWN").contains(release.getStatus()) || !StringUtils.hasText(release.getFileKey())) {
            throw new IllegalArgumentException("该版本不能上架");
        }
        // 首次上架时间用于追溯，恢复上架不得覆盖。
        if (release.getPublishedAt() == null) {
            release.setPublishedAt(LocalDateTime.now(ZoneOffset.UTC));
        }
        release.setStatus("PUBLISHED");
        if (!updateById(release)) {
            throw new ServiceException("上架失败，请刷新列表");
        }
        return release;
    }

    /**
     * 仅允许下架已发布的软件包。
     *
     * @param request 版本标识及修订号
     */
    @Transactional
    @DataPermission(permission = "plugin:appPackage:withdraw", tables = @DataPermissionTable(name = "app_release"))
    public void withdrawRelease(ReleaseChangeDTO request) {
        AppRelease release = getReleaseByRevision(request);
        if (!"PUBLISHED".equals(release.getStatus())) {
            throw new IllegalArgumentException("该版本未上架");
        }
        release.setStatus("WITHDRAWN");
        if (!updateById(release)) {
            throw new ServiceException("下架失败，请刷新列表");
        }
    }

    /**
     * 删除非上架版本，保留平台历史发布上限。
     *
     * @param request 版本标识及修订号
     */
    @Transactional
    @DataPermission(permission = "plugin:appPackage:delete", tables = @DataPermissionTable(name = "app_release"))
    public void deleteRelease(ReleaseChangeDTO request) {
        AppRelease release = getReleaseByRevision(request);
        if ("PUBLISHED".equals(release.getStatus())) {
            throw new IllegalArgumentException("请先下架该版本");
        }
        // 逻辑删除不自动套用实体乐观锁，必须把已核对的修订号放入删除条件。
        if (!lambdaUpdate().eq(AppRelease::getId, release.getId())
                .eq(AppRelease::getRevision, request.getRevision()).ne(AppRelease::getStatus, "PUBLISHED").remove()) {
            throw new ServiceException("删除失败，请刷新列表");
        }
    }

    /**
     * 核对可见版本，写入时再通过实体乐观锁或删除条件校验修订号。
     *
     * @param request 版本标识及修订号
     * @return 当前记录
     */
    private AppRelease getReleaseByRevision(ReleaseChangeDTO request) {
        AppRelease release = getById(request.getId());
        if (release == null || !request.getRevision().equals(release.getRevision())) {
            throw new IllegalArgumentException("版本不可见或已变更，请刷新列表");
        }
        return release;
    }

    /**
     * 仅在已上架的数据中查找本平台最高版本，下架自动回退。
     *
     * @param platform 客户端平台
     * @return 当前可下载版本或空
     */
    private AppRelease getCurrentRelease(String platform) {
        return lambdaQuery().eq(AppRelease::getPlatform, platform).eq(AppRelease::getStatus, "PUBLISHED")
                .orderByDesc(AppRelease::getVersionCode).page(new Page<AppRelease>(1, 1, false))
                .getRecords().stream().findFirst().orElse(null);
    }

    /**
     * 为客户端提供可公开的版本资料，低于最低支持版本时强制更新。
     *
     * @param query 客户端版本
     * @return 更新检查结果
     */
    public ClientUpdateVO checkUpdate(ClientUpdateDTO query) {
        AppRelease current = getCurrentRelease(query.getPlatform());
        if (current == null) {
            return new ClientUpdateVO();
        }
        ClientUpdateVO result = new ClientUpdateVO();
        BeanUtils.copyProperties(current, result);
        result.setUpdateAvailable(query.getVersionCode() < current.getVersionCode());
        result.setForceUpdate(query.getVersionCode() < current.getMinimumVersionCode());
        if (result.isUpdateAvailable()) {
            result.setDownloadUrl("download?pluginId=appPackage&operation=download&platform=" + current.getPlatform());
        }
        return result;
    }

    /**
     * 重新查询上架状态，不接受客户端指定附件。
     *
     * @param query 下载平台
     * @return 宿主内部附件定位信息
     */
    public DownloadVO getDownload(DownloadDTO query) {
        AppRelease current = getCurrentRelease(query.getPlatform());
        if (current == null) {
            return null;
        }
        DownloadVO result = new DownloadVO();
        result.setFileKey(current.getFileKey());
        return result;
    }
}
