package com.whim.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.whim.system.model.entity.SysSecurityBan;
import org.apache.ibatis.annotations.Mapper;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 封禁记录映射。
 */
@Mapper
public interface SysSecurityBanMapper extends BaseMapper<SysSecurityBan> {
}
