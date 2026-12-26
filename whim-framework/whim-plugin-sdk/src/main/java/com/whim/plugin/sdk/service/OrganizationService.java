package com.whim.plugin.sdk.service;

import com.whim.plugin.sdk.HostOperation;
import com.whim.plugin.sdk.model.vo.PluginDepartment;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 提供经当前操作者数据权限过滤的组织目录。
 */
@FunctionalInterface
public interface OrganizationService {

    /**
     * 查询可见的部门树，上级不可见的部门作为根节点。
     *
     * @param name 可选的部门名称筛选条件
     * @param status 可选的部门状态，0 正常，1 停用
     * @return 不含联系方式和审计信息的部门树
     */
    @HostOperation("organization.read")
    List<PluginDepartment> getDepartments(String name, Integer status);
}
