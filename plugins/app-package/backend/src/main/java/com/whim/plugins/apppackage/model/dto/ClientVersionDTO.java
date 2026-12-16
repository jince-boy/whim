package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 公开客户端平台和当前版本码。
 */
@Data
public class ClientVersionDTO {
    @NotBlank(message = "请选择客户端平台")
    private String platform;

    @Min(value = 0, message = "客户端版本码不能为负数")
    private Integer versionCode;
}
