package com.whim.system.model.dto.user;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/13
 * @description 用户已分配角色及候选角色的查询条件。
 */
@Data
public class SysUserRoleQueryDTO {
    @NotNull(message = "用户ID不能为空")
    private Long id;

    @Size(max = 64, message = "角色类型不能超过64个字符")
    private String roleType;
}
