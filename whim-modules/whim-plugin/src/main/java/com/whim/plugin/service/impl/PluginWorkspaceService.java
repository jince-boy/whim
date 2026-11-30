package com.whim.plugin.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.plugin.mapper.PluginWorkspaceMapper;
import com.whim.plugin.model.entity.PluginWorkspace;
import org.springframework.stereotype.Service;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 在宿主事务内保存插件私有数据库快照。
 */
@Service
public class PluginWorkspaceService extends ServiceImpl<PluginWorkspaceMapper, PluginWorkspace> {
}
