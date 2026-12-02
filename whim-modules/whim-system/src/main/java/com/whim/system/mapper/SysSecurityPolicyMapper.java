package com.whim.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.whim.system.model.entity.SysSecurityPolicy;
import org.apache.ibatis.annotations.Mapper;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 防护策略映射。
 */
@Mapper
public interface SysSecurityPolicyMapper extends BaseMapper<SysSecurityPolicy> {
}
