package com.whim.plugins.apppackage.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 客户端发行记录。
 */
@Data
@TableName("plugin_app_package_release")
public class Release {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String platform;
    private String versionName;
    private Integer versionCode;
    private Integer minimumVersionCode;
    private String releaseNotes;
    private String fileKey;
    private String fileName;
    private String downloadUrl;
    private Integer status;
    private Integer revision;
    private String publishTime;
    @TableLogic(value = "0", delval = "id")
    private Long deleted;
}
