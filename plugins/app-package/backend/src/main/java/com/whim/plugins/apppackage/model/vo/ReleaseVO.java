package com.whim.plugins.apppackage.model.vo;

import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 后台版本行，私有文件标识不向页面暴露。
 */
@Data
public class ReleaseVO {
    private Long id;
    private String platform;
    private String versionName;
    private int versionCode;
    private int minimumVersionCode;
    private String releaseNotes;
    private String fileName;
    private String downloadUrl;
    private int status;
    private int revision;
    private String publishTime;
    private boolean currentRelease;
}
