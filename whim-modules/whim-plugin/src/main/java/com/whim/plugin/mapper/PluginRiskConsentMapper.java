package com.whim.plugin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.whim.plugin.model.entity.PluginRiskConsent;
import org.apache.ibatis.annotations.Mapper;

/**
 * @author Jince
 * @date 2026/12/23
 * @description 插件风险确认记录持久化。
 */
@Mapper
public interface PluginRiskConsentMapper extends BaseMapper<PluginRiskConsent> {
}
