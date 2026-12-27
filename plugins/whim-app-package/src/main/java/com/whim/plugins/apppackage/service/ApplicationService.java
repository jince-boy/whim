package com.whim.plugins.apppackage.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.exception.ServiceException;
import com.whim.plugins.apppackage.mapper.SoftwareAppMapper;
import com.whim.plugins.apppackage.model.dto.ApplicationAddDTO;
import com.whim.plugins.apppackage.model.dto.ApplicationUpdateDTO;
import com.whim.plugins.apppackage.model.entity.ReleasePlatform;
import com.whim.plugins.apppackage.model.entity.SoftwareApp;
import com.whim.plugins.apppackage.model.vo.ApplicationVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 应用标识和渠道属于共享目录，具体发行记录独立执行操作级数据权限。
 */
@Service
@RequiredArgsConstructor
public class ApplicationService extends ServiceImpl<SoftwareAppMapper, SoftwareApp> {
    private final ReleasePlatformService platforms;

    /**
     * 查询应用目录，不携带发布记录或附件信息。
     *
     * @return 应用列表
     */
    public List<ApplicationVO> getApplications() {
        return lambdaQuery().orderByAsc(SoftwareApp::getId).list().stream().map(app -> {
            ApplicationVO result = new ApplicationVO();
            BeanUtils.copyProperties(app, result);
            return result;
        }).toList();
    }

    /**
     * 原子创建应用与各平台的正式、测试渠道。
     *
     * @param request 新应用信息
     */
    @Transactional
    public void addApplication(ApplicationAddDTO request) {
        SoftwareApp app = new SoftwareApp();
        BeanUtils.copyProperties(request, app);
        try {
            if (!save(app)) {
                throw new ServiceException("创建应用失败");
            }
        } catch (DuplicateKeyException exception) {
            throw new IllegalArgumentException("应用标识已被使用");
        }

        // 历史表的 platform 是长度为15的唯一关联键，新线路使用独立短键，原线路及历史版本码保持不变。
        List<ReleasePlatform> routes = new ArrayList<>();
        for (String client : List.of("ANDROID", "IOS", "HARMONY", "WINDOWS", "MACOS", "LINUX")) {
            for (String channel : List.of("stable", "beta")) {
                ReleasePlatform route = new ReleasePlatform();
                route.setId(IdWorker.getId());
                route.setPlatform("p" + Long.toString(route.getId(), 36));
                route.setClientPlatform(client);
                route.setChannel(channel);
                route.setAppCode(app.getAppCode());
                routes.add(route);
            }
        }
        if (!platforms.saveBatch(routes)) {
            throw new ServiceException("创建应用发布渠道失败");
        }
    }

    /**
     * 仅调整展示名称，保持客户端使用的应用标识不变。
     *
     * @param request 应用名称和修订号
     */
    public void updateApplication(ApplicationUpdateDTO request) {
        SoftwareApp change = new SoftwareApp();
        BeanUtils.copyProperties(request, change);
        if (!updateById(change)) {
            throw new IllegalArgumentException("应用已变更，请刷新后重试");
        }
    }
}
