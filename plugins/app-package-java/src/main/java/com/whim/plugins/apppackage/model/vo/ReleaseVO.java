package com.whim.plugins.apppackage.model.vo;

import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 后台可见版本信息，隐藏存储键。
 */
@Data
public class ReleaseVO {
    private Long id;
    private String platform;
    private Integer versionCode;
    private String versionName;
    private Integer minimumVersionCode;
    private String releaseNotes;
    private String fileName;
    private Long fileSize;
    private String status;
    private Integer revision;
    private java.time.LocalDateTime publishedAt;
}
