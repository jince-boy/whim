package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 登记客户端应用。
 */
@Data
public class ApplicationAddDTO {
    @NotBlank(message = "请填写应用标识")
    @Pattern(regexp = "[a-z][a-z0-9_-]{0,31}", message = "应用标识需以小写字母开头，最多32位，可包含数字、下划线和短横线")
    private String appCode;
    @NotBlank(message = "请填写应用名称")
    @Size(max = 60, message = "应用名称最多60个字符")
    private String name;
}
