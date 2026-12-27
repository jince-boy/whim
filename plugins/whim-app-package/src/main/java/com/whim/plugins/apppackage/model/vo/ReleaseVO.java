package com.whim.plugins.apppackage.model.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 管理端发行记录，隐藏宿主附件标识。
 */
@Data
public class ReleaseVO {
    private Long id;
    private String appCode;
    private String platform;
    private String channel;
    private String versionName;
    private Integer versionCode;
    private Integer minimumVersionCode;
    private String releaseNotes;
    private LocalDateTime publishedAt;
    private String fileName;
    private Long fileSize;
    private String externalUrl;
    private String status;
    private Integer revision;
    private Integer rollout;
    private Long downloadCount;
    private LocalDateTime createTime;
}
