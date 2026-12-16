package com.whim.plugin.service.impl;

import com.whim.core.auth.AuthenticationContext;
import com.whim.plugin.sdk.WhimOrganizationService;
import com.whim.plugin.sdk.model.vo.PluginDepartment;
import com.whim.system.model.dto.dept.SysDeptQueryDTO;
import com.whim.system.model.vo.dept.SysDeptVO;
import com.whim.system.service.ISysDeptService;
import lombok.RequiredArgsConstructor;
import com.whim.core.exception.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 将宿主部门查询作为稳定的插件能力公开。
 */
@Service
@RequiredArgsConstructor
public class PluginOrganizationService implements WhimOrganizationService {

    private final AuthenticationContext authentication;
    private final ISysDeptService departments;

    /**
     * 复用宿主的部门列表权限以及操作级数据过滤。
     *
     * @param name 可选的部门名称
     * @param status 可选的部门状态
     * @return 当前操作者可见的部门树
     */
    @Override
    public List<PluginDepartment> getDepartments(String name, Integer status) {
        if (!authentication.isLogin() || (!authentication.isSuperAdministrator()
                && !authentication.getCurrentUserInfo().getPermissionCodeSet().contains("system:dept:list"))) {
            throw new AccessDeniedException("没有部门列表权限");
        }
        if ((name != null && name.length() > 100) || (status != null && status != 0 && status != 1)) {
            throw new IllegalArgumentException("组织查询条件无效");
        }
        SysDeptQueryDTO query = new SysDeptQueryDTO();
        query.setDeptName(name);
        query.setStatus(status);
        // 调用宿主代理方法，保留其按 system:dept:list 解析的数据范围。
        return departments.getDeptList(query).stream().map(this::toPluginDepartment).toList();
    }

    /**
     * 转换部门节点，只公开插件契约承诺的字段。
     *
     * @param department 当前可见的宿主部门节点
     * @return 插件部门节点
     */
    private PluginDepartment toPluginDepartment(SysDeptVO department) {
        return new PluginDepartment(department.getId().toString(), department.getDeptName(),
                department.getChildren().stream().map(this::toPluginDepartment).toList());
    }
}
