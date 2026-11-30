package com.whim.plugin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.whim.plugin.model.entity.InstalledPlugin;
import org.apache.ibatis.annotations.Mapper;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 插件安装记录持久化。
 */
@Mapper
public interface InstalledPluginMapper extends BaseMapper<InstalledPlugin> {
}
