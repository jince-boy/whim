package com.whim.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.whim.system.model.entity.SysSecurityEvent;
import org.apache.ibatis.annotations.Mapper;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 安全事件原子聚合映射。
 */
@Mapper
public interface SysSecurityEventMapper extends BaseMapper<SysSecurityEvent> {
    /**
     * 原子记录一次命中，避免多实例重复生成事件及关联封禁。
     *
     * @param event 本次命中的现场数据
     */
    void addSecurityEventHit(SysSecurityEvent event);
}
