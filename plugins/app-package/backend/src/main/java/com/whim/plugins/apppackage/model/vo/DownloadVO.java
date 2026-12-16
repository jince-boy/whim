package com.whim.plugins.apppackage.model.vo;

import lombok.Value;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 宿主内部使用的已发布安装包位置。
 */
@Value
public class DownloadVO {
    String fileKey;
    String fileName;
    String downloadUrl;
}
