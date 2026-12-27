package com.whim.plugins.apppackage.model.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 软件包发行记录。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AppRelease extends BaseEntity {
    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long deptId;
    private String platform;
    private Integer versionCode;
    private String versionName;
    private Integer minimumVersionCode;
    private String releaseNotes;
    private String fileKey;
    private String fileName;
    private Long fileSize;
    private String externalUrl;
    private Integer rollout;
    private Long downloadCount;
    private String status;
    @com.baomidou.mybatisplus.annotation.Version
    private Integer revision;
    private java.time.LocalDateTime publishedAt;
    @TableLogic
    private Long deleted;
}
