package com.whim.plugin.sdk;

import com.whim.plugin.sdk.model.vo.PluginDepartment;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 使用当前操作者身份读取宿主组织目录。
 */
@FunctionalInterface
public interface WhimOrganizationService {

    /**
     * 查询当前操作者在部门列表权限范围内可见的部门树。
     *
     * @param name 可选的部门名称筛选条件
     * @param status 可选的部门状态，0 正常，1 停用
     * @return 不含联系方式和审计信息的部门树
     */
    List<PluginDepartment> getDepartments(String name, Integer status);
}
