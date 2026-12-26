package com.whim.plugin.runtime.host;

import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.UnauthenticatedException;
import com.whim.mybatisplus.annotation.DataPermission;
import com.whim.mybatisplus.annotation.DataPermissionTable;
import com.whim.plugin.sdk.model.vo.EmployeeSummaryVO;
import com.whim.plugin.sdk.model.vo.PluginDepartment;
import com.whim.plugin.sdk.service.DictionaryService;
import com.whim.plugin.sdk.service.EmployeeService;
import com.whim.plugin.sdk.service.OrganizationService;
import com.whim.system.model.dto.dept.SysDeptQueryDTO;
import com.whim.system.model.entity.SysUser;
import com.whim.system.model.vo.dept.SysDeptVO;
import com.whim.system.model.vo.dict.SysDictDataVO;
import com.whim.system.service.ISysDeptService;
import com.whim.system.service.ISysDictDataService;
import com.whim.system.service.ISysUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 向插件提供当前用户可见的部门、员工摘要和系统字典。
 */
@Service
@RequiredArgsConstructor
public class PluginSystemService implements OrganizationService, EmployeeService, DictionaryService {

    private final AuthenticationContext authentication;
    private final ISysDeptService departments;
    private final ISysUserService users;
    private final ISysDictDataService dictionaries;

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

    /**
     * 按系统字典顺序查询选项，不向插件暴露管理字段及备注。
     *
     * @param type 字典类型编码
     * @return 字典值和标签的映射
     */
    @Override
    public Map<String, String> getDictionaryOptions(String type) {
        // 插件获得字典能力后，仍须校验当前操作者的登录态。
        if (!authentication.isLogin()) {
            throw new UnauthenticatedException("访问系统字典需要登录");
        }
        if (type == null || type.isBlank() || type.length() > 100) {
            throw new IllegalArgumentException("字典类型编码无效");
        }
        // 通过系统服务代理读取已排序的选项，复用按字典类型缓存及写入失效规则。
        Map<String, String> options = new LinkedHashMap<>();
        for (SysDictDataVO entry : dictionaries.getDictDataByType(type)) {
            options.put(entry.getValue(), entry.getLabel());
        }
        return options;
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
