package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 客户端发布线路，未传分组时只接收全量版本。
 */
@Data
public class ClientTargetDTO {
    @NotBlank(message = "请填写应用标识")
    @Pattern(regexp = "[a-z][a-z0-9_-]{0,31}", message = "应用标识需以小写字母开头，最多32位，可包含数字、下划线和短横线")
    private String appCode = "default";
    @NotBlank(message = "请选择平台")
    @Pattern(regexp = "ANDROID|IOS|HARMONY|WINDOWS|MACOS|LINUX", message = "不支持该客户端平台")
    private String platform;
    @NotBlank(message = "请选择渠道")
    @Pattern(regexp = "stable|beta", message = "发布渠道无效")
    private String channel = "stable";
    @NotNull(message = "灰度分组不能为空")
    @Min(value = 0, message = "灰度分组不能小于0")
    @Max(value = 99, message = "灰度分组不能超过99")
    private Integer bucket = 99;
}
