package com.whim.plugins.apppackage.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 平台发布版本上限。
 */
@Data
@TableName("plugin_app_package_platform")
public class Platform {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String platform;
    private Integer lastCode;
    @TableLogic(value = "0", delval = "id")
    private Long deleted;
}
