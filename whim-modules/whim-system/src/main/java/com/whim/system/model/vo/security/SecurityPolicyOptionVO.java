package com.whim.system.model.vo.security;

import com.whim.system.model.entity.SysSecurityPolicy;
import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/04
 * @description 安全事件筛选使用的策略选项。
 */
@Data
@AutoMapper(target = SysSecurityPolicy.class, convertGenerate = false)
public class SecurityPolicyOptionVO {
    private String ruleCode;
    private String ruleName;
}
