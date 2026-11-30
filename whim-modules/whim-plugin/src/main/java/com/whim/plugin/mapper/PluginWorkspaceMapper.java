package com.whim.plugin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.whim.plugin.model.entity.PluginWorkspace;
import org.apache.ibatis.annotations.Mapper;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 插件私有数据库持久化。
 */
@Mapper
public interface PluginWorkspaceMapper extends BaseMapper<PluginWorkspace> {
}
