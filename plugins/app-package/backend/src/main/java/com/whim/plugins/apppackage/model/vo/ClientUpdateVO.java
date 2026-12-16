package com.whim.plugins.apppackage.model.vo;

import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 客户端更新结果，不暴露私有附件标识。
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
