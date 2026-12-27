package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 草稿可编辑内容与由宿主注入的附件。
 */
@Data
public class ReleaseDetailsDTO {
    @NotBlank(message = "请填写版本名称")
    @Size(max = 64, message = "版本名称最多64个字符")
    private String versionName;
    @NotNull(message = "请填写最低支持版本码")
    @Min(value = 0, message = "最低支持版本码不能小于0")
    private Integer minimumVersionCode;
    @NotBlank(message = "请填写更新说明")
    @Size(max = 2000, message = "更新说明最多2000个字符")
    private String releaseNotes;
    @NotNull(message = "请填写发布比例")
    @Min(value = 1, message = "发布比例至少为1%")
    @Max(value = 100, message = "发布比例不能超过100%")
    private Integer rollout;
    @Size(max = 1024, message = "下载地址最多1024个字符")
    private String externalUrl;
    @Valid
    private ReleaseAttachmentDTO attachment;
}
