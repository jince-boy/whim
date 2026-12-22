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
    @Transactional
    public Long addRelease(ReleaseAddDTO request) {
        ReleasePlatform platform = lambdaQuery().eq(ReleasePlatform::getPlatform, request.getPlatform()).last("FOR UPDATE").one();
        // 只检查编号是否可用，不能泄露其他部门的草稿内容。
        if (platform == null || request.getVersionCode() <= platform.getPublishedLimit()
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
    @Transactional
    public void publishRelease(ReleaseChangeDTO request) {
        AppRelease published = releases.publishRelease(request);
        ReleasePlatform platform = lambdaQuery().eq(ReleasePlatform::getPlatform, published.getPlatform()).last("FOR UPDATE").one();
        if (published.getVersionCode() > platform.getPublishedLimit()) {
            platform.setPublishedLimit(published.getVersionCode());
            if (!updateById(platform)) {
                throw new ServiceException("更新平台历史发布上限失败");
            }
        }
    }
}
