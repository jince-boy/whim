package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 修改应用展示名称。
 */
@Data
public class ApplicationUpdateDTO {
    @NotNull(message = "请选择应用")
    private Long id;
    @NotNull(message = "缺少应用修订号")
    private Integer revision;
    @NotBlank(message = "请填写应用名称")
    @Size(max = 60, message = "应用名称最多60个字符")
    private String name;
}
