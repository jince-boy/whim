package com.whim.plugin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.whim.plugin.model.entity.PluginPackagePart;
import org.apache.ibatis.annotations.Mapper;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 插件原始包分块持久化。
 */
@Mapper
public interface PluginPackagePartMapper extends BaseMapper<PluginPackagePart> {
}
