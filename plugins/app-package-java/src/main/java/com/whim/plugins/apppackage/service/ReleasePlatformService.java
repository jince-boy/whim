package com.whim.plugins.apppackage.service;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.exception.ServiceException;
import com.whim.plugins.apppackage.mapper.ReleasePlatformMapper;
import com.whim.plugins.apppackage.model.dto.ReleaseAddDTO;
import com.whim.plugins.apppackage.model.dto.ReleaseChangeDTO;
import com.whim.plugins.apppackage.model.entity.AppRelease;
import com.whim.plugins.apppackage.model.entity.ReleasePlatform;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 跨部门统一分配各平台的版本码，发行记录的可见性由发行服务核验。
 */
@Service
@RequiredArgsConstructor
public class ReleasePlatformService extends ServiceImpl<ReleasePlatformMapper, ReleasePlatform> {
    private final ReleaseService releases;

    /**
     * 持有平台行锁并在全部部门间核对编号，避免并发创建较低版本。
     *
     * @param request 草稿信息
     * @return 新增记录标识
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Long addRelease(ReleaseAddDTO request) {
        ReleasePlatform platform = lockPlatform(request.getPlatform());
        // 只检查编号是否可用，不能泄露其他部门的草稿内容。
        if (request.getVersionCode() <= platform.getPublishedLimit()
                || releases.lambdaQuery().eq(AppRelease::getPlatform, request.getPlatform())
                .ge(AppRelease::getVersionCode, request.getVersionCode()).exists()) {
            throw new IllegalArgumentException("版本码须高于同平台现有版本和历史发布上限");
        }
        return releases.addRelease(request);
    }

    /**
     * 在同一事务中发布并记录不可回退的历史上限。
     *
     * @param request 版本标识及修订号
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void publishRelease(ReleaseChangeDTO request) {
        AppRelease published = releases.publishRelease(request);
        ReleasePlatform platform = lockPlatform(published.getPlatform());
        if (published.getVersionCode() > platform.getPublishedLimit()) {
            platform.setPublishedLimit(published.getVersionCode());
            if (!updateById(platform)) {
                throw new ServiceException("更新平台历史发布上限失败");
            }
        }
    }

    /**
     * 在当前事务内取得平台行的写锁并读取最新发布上限。
     *
     * @param platform 发布平台
     * @return 已加锁的平台记录
     */
    private ReleasePlatform lockPlatform(String platform) {
        // MySQL 8.0.12 的表级账号会拒绝 FOR UPDATE。对唯一平台行做等值更新取得行锁，
        // 不改动发布上限和审计字段，随后按读已提交隔离级别读取持锁期间的最新值。
        lambdaUpdate().eq(ReleasePlatform::getPlatform, platform).setSql("published_limit = published_limit").update();
        ReleasePlatform current = lambdaQuery().eq(ReleasePlatform::getPlatform, platform).one();
        if (current == null) {
            throw new ServiceException("发布平台不存在");
        }
        return current;
    }
}
