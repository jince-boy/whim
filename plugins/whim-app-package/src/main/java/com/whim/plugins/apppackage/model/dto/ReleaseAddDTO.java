package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 新版本的发行范围和版本号。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ReleaseAddDTO extends ReleaseDetailsDTO {
    @NotBlank(message = "请填写应用标识")
    @Pattern(regexp = "[a-z][a-z0-9_-]{0,31}", message = "应用标识需以小写字母开头，最多32位，可包含数字、下划线和短横线")
    private String appCode;
    @NotBlank(message = "请选择平台")
    @Pattern(regexp = "ANDROID|IOS|HARMONY|WINDOWS|MACOS|LINUX", message = "不支持该客户端平台")
    private String platform;
    @NotBlank(message = "请选择渠道")
    @Pattern(regexp = "stable|beta", message = "发布渠道无效")
    private String channel;
    @NotNull(message = "请填写版本码")
    @Min(value = 1, message = "版本码至少为1")
    private Integer versionCode;
}
