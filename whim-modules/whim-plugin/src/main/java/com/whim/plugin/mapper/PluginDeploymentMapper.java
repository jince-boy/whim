package com.whim.plugin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.whim.plugin.model.entity.PluginDeployment;
import org.apache.ibatis.annotations.Mapper;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 插件部署记录持久化。
 */
@Mapper
public interface PluginDeploymentMapper extends BaseMapper<PluginDeployment> {
}
