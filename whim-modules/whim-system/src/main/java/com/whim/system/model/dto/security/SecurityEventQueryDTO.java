package com.whim.system.model.dto.security;

import com.whim.mybatisplus.model.dto.PageQueryDTO;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 安全事件查询条件。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SecurityEventQueryDTO extends PageQueryDTO {
    private Long id;
    private String ipAddress;
    private String ruleCode;
}
