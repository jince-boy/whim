package com.whim.plugin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.whim.plugin.model.entity.PluginAttachment;
import org.apache.ibatis.annotations.Mapper;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 插件附件持久化。
 */
@Mapper
public interface PluginAttachmentMapper extends BaseMapper<PluginAttachment> {
}
