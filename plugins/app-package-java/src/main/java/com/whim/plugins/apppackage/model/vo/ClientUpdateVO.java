package com.whim.plugins.apppackage.model.vo;

import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 对外发布的更新说明与相对下载地址。
 */
@Data
public class ClientUpdateVO {
    private boolean updateAvailable;
    private boolean forceUpdate;
    private String versionName;
    private Integer versionCode;
    private Integer minimumVersionCode;
    private String releaseNotes;
    private String downloadUrl;
}
