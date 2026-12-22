package com.whim.plugin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.whim.plugin.model.entity.PluginDatabaseAccount;
import org.apache.ibatis.annotations.Mapper;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 插件临时账号登记。
 */
@Mapper
public interface PluginDatabaseAccountMapper extends BaseMapper<PluginDatabaseAccount> {
}
