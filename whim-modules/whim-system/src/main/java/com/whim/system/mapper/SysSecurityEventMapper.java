package com.whim.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.whim.system.model.entity.SysSecurityEvent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.Map;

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

    /**
     * 批量清理自读取后未再命中的历史事件。
     *
     * @param hits 事件编号与已核对的命中次数
     * @param cutoff 本次清理时间
     * @return 实际清理行数
     */
    int clearSecurityEventHistory(@Param("hits") Map<Long, Long> hits, @Param("cutoff") LocalDateTime cutoff);
}
