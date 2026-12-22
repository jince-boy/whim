package com.whim.plugin.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 临时账号回收清单，属于运行资源，账号回收后同步移除。
 */
@Data
public class PluginDatabaseAccount {
    @TableId(type = IdType.INPUT)
    private String username;
    private String databaseKey;
}
