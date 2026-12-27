package com.whim.plugins.apppackage.service;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.plugins.apppackage.mapper.ReleasePlatformMapper;
import com.whim.plugins.apppackage.model.entity.ReleasePlatform;
import org.springframework.stereotype.Service;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 管理每个应用各平台渠道的独立发布上限。
 */
@Service
public class ReleasePlatformService extends ServiceImpl<ReleasePlatformMapper, ReleasePlatform> {

    /**
     * 定位指定的发布线路，兼容早期默认应用的四个平台。
     *
     * @param appCode 应用标识
     * @param platform 客户端平台
     * @param channel 发布渠道
     * @param lock 是否锁定该线路以串行分配版本码
     * @return 匹配的线路，不存在时为空
     */
    public ReleasePlatform getPlatform(String appCode, String platform, String channel, boolean lock) {
        // 版本分配和首次上架需要行锁，普通客户端检查不持有排他锁。
        return lambdaQuery().eq(ReleasePlatform::getAppCode, appCode).eq(ReleasePlatform::getChannel, channel)
                .and(route -> route.eq(ReleasePlatform::getClientPlatform, platform)
                        .or(old -> old.isNull(ReleasePlatform::getClientPlatform).eq(ReleasePlatform::getPlatform, platform)))
                .last(lock, "FOR UPDATE").one();
    }
}
