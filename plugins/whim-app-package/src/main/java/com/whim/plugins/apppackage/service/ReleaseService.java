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
import com.whim.plugins.apppackage.model.dto.ClientTargetDTO;
import com.whim.plugins.apppackage.model.dto.ClientUpdateDTO;
import com.whim.plugins.apppackage.model.dto.DownloadDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseAddDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseAttachmentDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseChangeDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseDetailsDTO;
import com.whim.plugins.apppackage.model.dto.ReleasePageDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseUpdateDTO;
import com.whim.plugins.apppackage.model.dto.RolloutDTO;
import com.whim.plugins.apppackage.model.entity.AppRelease;
import com.whim.plugins.apppackage.model.entity.ReleasePlatform;
import com.whim.plugins.apppackage.model.vo.ClientUpdateVO;
import com.whim.plugins.apppackage.model.vo.DownloadVO;
import com.whim.plugins.apppackage.model.vo.ReleaseVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.function.Function;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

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
            "WINDOWS", Set.of("exe", "msi", "msix", "msixbundle", "appx", "appxbundle", "zip"),
            "MACOS", Set.of("dmg", "pkg", "zip"), "LINUX", Set.of("deb", "rpm", "appimage", "gz", "xz", "zip"));
    private final AuthenticationContext authentication;
    private final ReleasePlatformService platforms;

    /**
     * 查询当前操作可见的软件包，不返回附件标识。
     *
     * @param query 筛选与分页条件
     * @return 版本分页
     */
    @DataPermission(permission = "plugin:appPackage:page", tables = @DataPermissionTable(name = "app_release"))
    public PageDataVO<ReleaseVO> getReleasePage(ReleasePageDTO query) {
        // 一次加载当前应用的全部匹配线路，分页内不再逐条查询平台信息。
        Map<String, ReleasePlatform> routes = platforms.lambdaQuery()
                .eq(ReleasePlatform::getAppCode, query.getAppCode())
                .eq(query.getChannel() != null, ReleasePlatform::getChannel, query.getChannel())
                .list().stream().filter(route -> query.getPlatform() == null || query.getPlatform().equals(route.getClientPlatform()))
                .collect(Collectors.toMap(ReleasePlatform::getPlatform, Function.identity()));
        if (routes.isEmpty()) {
            return new PageDataVO<>(query.getPage());
        }
        return new PageDataVO<>(lambdaQuery().in(AppRelease::getPlatform, routes.keySet())
                .eq(query.getStatus() != null, AppRelease::getStatus, query.getStatus())
                .like(StringUtils.hasText(query.getVersionName()), AppRelease::getVersionName, query.getVersionName())
                .orderByDesc(AppRelease::getId).page(query.getPage())
                .convert(item -> {
                    ReleaseVO visible = new ReleaseVO();
                    BeanUtils.copyProperties(item, visible);
                    ReleasePlatform route = routes.get(item.getPlatform());
                    visible.setAppCode(route.getAppCode());
                    visible.setPlatform(route.getClientPlatform());
                    visible.setChannel(route.getChannel());
                    return visible;
                }));
    }

    /**
     * 创建当前用户所属部门的草稿。
     *
     * @param request 首次上传信息
     * @return 新版主键
     */
    @Transactional
    @DataPermission(permission = "plugin:appPackage:add", tables = @DataPermissionTable(name = "app_release"))
    public Long addRelease(ReleaseAddDTO request) {
        Long department = authentication.getCurrentUserInfo().getDeptId();
        DataPermissionContext.checkOwnership("app_release", authentication.getUserId(), department);
        ReleasePlatform route = platforms.getPlatform(request.getAppCode(), request.getPlatform(), request.getChannel(), true);
        if (route == null) {
            throw new IllegalArgumentException("应用或发布渠道不存在");
        }
        // 跨部门仅核对编号是否已占用，锁定读避免并发事务使用旧快照分配倒序版本。
        if (request.getVersionCode() <= route.getPublishedLimit()
                || DataPermissionContext.getMetadata(() -> lambdaQuery().select(AppRelease::getId)
                        .eq(AppRelease::getPlatform, route.getPlatform())
                        .ge(AppRelease::getVersionCode, request.getVersionCode())
                        .last("LIMIT 1 FOR UPDATE").one() != null)) {
            throw new IllegalArgumentException("版本码须高于该应用、平台及渠道的现有版本和历史发布上限");
        }
        AppRelease release = new AppRelease();
        BeanUtils.copyProperties(request, release);
        release.setPlatform(route.getPlatform());
        release.setDeptId(department);
        release.setStatus("DRAFT");
        release.setRevision(0);
        validateDraft(release, request, request.getPlatform(), request.getVersionCode(), null);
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
        ReleasePlatform route = platforms.lambdaQuery().eq(ReleasePlatform::getPlatform, current.getPlatform()).one();
        validateDraft(change, request, route.getClientPlatform(), current.getVersionCode(), current);
        // 乐观锁防止在读取草稿后覆盖已上架的版本。
        if (!updateById(change)) {
            throw new ServiceException("草稿已变更，请刷新后重试");
        }
    }

    /**
     * 校验版本范围并按平台匹配真实文件名。
     *
     * @param change 待写入数据
     * @param request 草稿资料
     * @param platform 既定平台
     * @param versionCode 既定版本码
     * @param current 修改前的草稿，新增时为空
     */
    private void validateDraft(AppRelease change, ReleaseDetailsDTO request, String platform, int versionCode,
                               AppRelease current) {
        if (change.getMinimumVersionCode() > versionCode) {
            throw new IllegalArgumentException("最低支持版本码不能超过当前版本码");
        }
        ReleaseAttachmentDTO file = request.getAttachment();
        // 下载来源必须互斥，改用外链时清空附件引用；历史文件仍归宿主管理。
        if (StringUtils.hasText(request.getExternalUrl())) {
            if (file != null) {
                throw new IllegalArgumentException("上传文件与外部下载地址只能选择一项");
            }
            URI address;
            try {
                address = URI.create(request.getExternalUrl().strip());
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("外部下载地址格式不正确");
            }
            if (!"https".equalsIgnoreCase(address.getScheme()) || address.getHost() == null
                    || address.getRawUserInfo() != null || address.getPort() > 65535 || address.getPort() == 0) {
                throw new IllegalArgumentException("请填写不含账号密码的 HTTPS 下载地址");
            }
            change.setExternalUrl(address.toString());
            change.setFileKey("");
            change.setFileName("");
            change.setFileSize(0L);
            return;
        }
        change.setExternalUrl("");
        if (file == null && (current == null || !StringUtils.hasText(current.getFileKey()))) {
            throw new IllegalArgumentException("请上传安装文件或填写外部下载地址");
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
     */
    @Transactional
    @DataPermission(permission = "plugin:appPackage:publish", tables = @DataPermissionTable(name = "app_release"))
    public void publishRelease(ReleaseChangeDTO request) {
        AppRelease release = getReleaseByRevision(request);
        if (!Set.of("DRAFT", "WITHDRAWN").contains(release.getStatus())) {
            throw new IllegalArgumentException("该版本不能上架");
        }
        ReleasePlatform route = platforms.lambdaQuery().eq(ReleasePlatform::getPlatform, release.getPlatform())
                .last("FOR UPDATE").one();
        // 旧草稿不能越过已经发布的更高版本，恢复曾经发布的版本不降低历史上限。
        if (release.getPublishedAt() == null && release.getVersionCode() <= route.getPublishedLimit()) {
            throw new IllegalArgumentException("该草稿版本码已过期，请创建更高版本");
        }
        if (release.getVersionCode() > route.getPublishedLimit()) {
            route.setPublishedLimit(release.getVersionCode());
            if (!platforms.updateById(route)) {
                throw new ServiceException("更新历史发布上限失败");
            }
        }
        // 保留首次上架时间。局部更新不得回写快照中的下载计数。
        AppRelease change = new AppRelease();
        BeanUtils.copyProperties(request, change);
        change.setStatus("PUBLISHED");
        if (release.getPublishedAt() == null) {
            change.setPublishedAt(LocalDateTime.now(ZoneOffset.UTC));
        }
        if (!updateById(change)) {
            throw new ServiceException("上架失败，请刷新列表");
        }
    }

    /**
     * 允许已上架版本扩大覆盖范围，缩小范围需先下架并重新发布新版本。
     *
     * @param request 目标版本和新比例
     */
    @Transactional
    @DataPermission(permission = "plugin:appPackage:expand", tables = @DataPermissionTable(name = "app_release"))
    public void expandRollout(RolloutDTO request) {
        AppRelease current = getReleaseByRevision(request);
        // 防止原本能更新的客户端在同一版本突然失去下载权限。
        if (!"PUBLISHED".equals(current.getStatus()) || request.getRollout() <= current.getRollout()) {
            throw new IllegalArgumentException("只能扩大已上架版本的发布比例");
        }
        AppRelease change = new AppRelease();
        BeanUtils.copyProperties(request, change);
        if (!updateById(change)) {
            throw new ServiceException("版本已变更，请刷新后重试");
        }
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
        // 状态更新只写必要字段，避免覆盖并发下载计数。
        AppRelease change = new AppRelease();
        BeanUtils.copyProperties(request, change);
        change.setStatus("WITHDRAWN");
        if (!updateById(change)) {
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
     * 只选客户端命中的已上架版本，未进入灰度的客户端自动回退至上一可用版本。
     *
     * @param query 客户端平台、渠道和分组
     * @return 可用的最高版本，没有时为空
     */
    private AppRelease getCurrentRelease(ClientTargetDTO query) {
        ReleasePlatform route = platforms.getPlatform(query.getAppCode(), query.getPlatform(), query.getChannel(), false);
        if (route == null) {
            return null;
        }
        return lambdaQuery().eq(AppRelease::getPlatform, route.getPlatform())
                .eq(AppRelease::getStatus, "PUBLISHED").gt(AppRelease::getRollout, query.getBucket())
                .orderByDesc(AppRelease::getVersionCode).page(new Page<AppRelease>(1, 1, false))
                .getRecords().stream().findFirst().orElse(null);
    }

    /**
     * 公开检查更新，低于最低支持版本码的客户端必须更新。
     *
     * @param query 当前客户端信息
     * @return 更新策略和可用下载地址
     */
    public ClientUpdateVO checkUpdate(ClientUpdateDTO query) {
        AppRelease current = getCurrentRelease(query);
        ClientUpdateVO result = new ClientUpdateVO();
        if (current == null) {
            return result;
        }
        BeanUtils.copyProperties(current, result);
        result.setUpdateAvailable(query.getVersionCode() < current.getVersionCode());
        result.setForceUpdate(query.getVersionCode() < current.getMinimumVersionCode());
        if (result.isUpdateAvailable()) {
            // 本地链接固定检查时的版本码，下载时仍要复核上架状态和灰度范围。
            result.setDownloadUrl(StringUtils.hasText(current.getExternalUrl()) ? current.getExternalUrl()
                    : "download?pluginId=appPackage&operation=download&appCode=" + query.getAppCode()
                    + "&platform=" + query.getPlatform() + "&channel=" + query.getChannel()
                    + "&bucket=" + query.getBucket() + "&versionCode=" + current.getVersionCode());
        }
        return result;
    }

    /**
     * 校验下载范围并记录宿主受理的本地下载请求。
     *
     * @param query 下载条件
     * @return 宿主附件定位信息，版本已变化或不可下载时为空
     */
    @Transactional
    public DownloadVO getDownload(DownloadDTO query) {
        AppRelease current = getCurrentRelease(query);
        if (current == null || !StringUtils.hasText(current.getFileKey())
                || query.getVersionCode() != null && !query.getVersionCode().equals(current.getVersionCode())) {
            return null;
        }
        // 仅原子累加本地下载请求数；下载流由宿主事务外输出，不能推断客户端是否安装成功。
        if (!lambdaUpdate().eq(AppRelease::getId, current.getId()).eq(AppRelease::getStatus, "PUBLISHED")
                .gt(AppRelease::getRollout, query.getBucket()).setIncrBy(AppRelease::getDownloadCount, 1).update()) {
            return null;
        }
        DownloadVO result = new DownloadVO();
        result.setFileKey(current.getFileKey());
        return result;
    }
}
