package com.whim.plugins.apppackage.model.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 仅包含允许客户端获取的发行信息。
 */
@Data
public class ClientUpdateVO {
    private boolean updateAvailable;
    private boolean forceUpdate;
    private String versionName;
    private Integer versionCode;
    private Integer minimumVersionCode;
    private String releaseNotes;
    private LocalDateTime publishedAt;
    private String downloadUrl;
}
