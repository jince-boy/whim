package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 创建版本草稿所需的版本及分发信息。
 */
@Data
public class ReleaseAddDTO {
    @NotBlank(message = "请选择平台")
    private String platform;

    @NotBlank(message = "请输入版本名称")
    @Size(max = 40, message = "版本名称最多 40 个字符")
    private String versionName;

    @Min(value = 1, message = "版本码必须大于零")
    private int versionCode;

    @Min(value = 1, message = "最低支持版本码必须大于零")
    private int minimumVersionCode;

    @NotBlank(message = "请填写更新说明")
    @Size(max = 2000, message = "更新说明最多 2000 个字符")
    private String releaseNotes;

    @NotBlank(message = "请选择分发方式")
    private String delivery;

    @Size(max = 2048, message = "下载链接最多 2048 个字符")
    private String downloadUrl;
}
