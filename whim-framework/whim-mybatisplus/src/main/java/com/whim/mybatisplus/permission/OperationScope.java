package com.whim.mybatisplus.permission;

import com.whim.core.auth.model.RoleInfo;
import com.whim.core.auth.model.UserInfo;
import com.whim.core.exception.DataAccessDeniedException;
import com.whim.mybatisplus.model.enums.DataScopeType;
import lombok.Value;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 从登录快照归并确切操作的数据范围，供注解切面与动态插件权限共用。
 */
@Value
public class OperationScope {
    boolean all;
    boolean self;
    Set<Long> departmentIds;

    /**
     * 只合并实际授予指定权限的角色，缺少登录授权快照时拒绝访问。
     *
     * @param user 当前登录账号
     * @param permission 完整操作权限码
     * @return 当前操作的有效范围
     */
    public static OperationScope getScope(UserInfo user, String permission) {
        boolean all = user.isSuperAdministrator();
        boolean self = false;
        Set<Long> departmentIds = new LinkedHashSet<>();
        // 超级管理员身份与角色无关；普通账号只有授予当前确切操作的角色才贡献数据范围。
        if (!all) {
            Set<Long> roleIds = user.getPermissionRoleIds().getOrDefault(permission, Set.of());
            List<RoleInfo> roles = user.getRoleInfoList().stream()
                    .filter(role -> roleIds.contains(role.getRoleId())).toList();
            if (roles.isEmpty()) {
                throw new DataAccessDeniedException("登录上下文缺少本次操作的角色范围，请重新登录");
            }
            for (RoleInfo role : roles) {
                switch (DataScopeType.fromCode(role.getDataScope())) {
                    case ALL -> all = true;
                    case SELF -> self = true;
                    case CUSTOM_DEPARTMENTS, OWN_DEPARTMENT, DEPARTMENT_AND_DESCENDANTS -> {
                        Set<Long> roleDepartments = user.getRoleDepartmentIds().get(role.getRoleId());
                        if (roleDepartments == null) {
                            throw new DataAccessDeniedException("登录上下文缺少角色部门范围，请重新登录");
                        }
                        departmentIds.addAll(roleDepartments);
                    }
                }
                if (all) {
                    break;
                }
            }
        }
        return new OperationScope(all, self, Collections.unmodifiableSet(departmentIds));
    }
}
