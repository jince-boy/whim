package com.whim.plugin.service.impl;

import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.AccessDeniedException;
import com.whim.mybatisplus.annotation.DataPermission;
import com.whim.mybatisplus.annotation.DataPermissionTable;
import com.whim.plugin.sdk.model.vo.EmployeeSummaryVO;
import com.whim.plugin.sdk.service.EmployeeService;
import com.whim.system.model.entity.SysUser;
import com.whim.system.service.ISysUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 在用户列表的功能与数据权限内提供最小员工摘要。
 */
@Service
@RequiredArgsConstructor
public class PluginEmployeeService implements EmployeeService {
    private final AuthenticationContext authentication;
    private final ISysUserService users;

    /**
     * 一次查询可见账号，按输入顺序去重返回。
     *
     * @param employeeIds 员工账号主键
     * @return 已过滤的姓名和主键
     */
    @Override
    @DataPermission(permission = "system:user:list", tables = @DataPermissionTable(name = "sys_user", userColumn = "id"))
    public List<EmployeeSummaryVO> getEmployeeSummariesByIds(List<Long> employeeIds) {
        // 安装授权不能代替操作者本人的用户列表权限。
        if (!authentication.isLogin() || (!authentication.isSuperAdministrator()
                && !authentication.getCurrentUserInfo().getPermissionCodeSet().contains("system:user:list"))) {
            throw new AccessDeniedException("没有用户列表权限");
        }
        if (employeeIds == null || employeeIds.size() > 200 || employeeIds.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("员工查询最多允许 200 个非空主键");
        }
        if (employeeIds.isEmpty()) {
            return List.of();
        }
        List<Long> ids = employeeIds.stream().distinct().toList();
        Map<Long, EmployeeSummaryVO> summaries = users.lambdaQuery().select(SysUser::getId, SysUser::getName)
                .in(SysUser::getId, ids).list().stream().collect(Collectors.toMap(SysUser::getId,
                        user -> new EmployeeSummaryVO(user.getId(), user.getName())));
        return ids.stream().map(summaries::get).filter(Objects::nonNull).toList();
    }
}
