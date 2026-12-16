package com.whim.plugins.apppackage.service;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.plugins.apppackage.mapper.PlatformMapper;
import com.whim.plugins.apppackage.model.entity.Platform;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 平台发布版本上限服务。
 */
public class PlatformService extends ServiceImpl<PlatformMapper, Platform> {

    /**
     * 获取经宿主初始化的平台版本上限，缺少初始化数据时禁止发布。
     *
     * @param platform 平台编码
     * @return 平台记录
     */
    public Platform getPlatform(String platform) {
        Platform result = lambdaQuery().eq(Platform::getPlatform, platform).one();
        if (result == null) {
            throw new IllegalArgumentException("该平台未初始化");
        }
        return result;
    }
}
