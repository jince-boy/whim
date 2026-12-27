package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 扩大已上架版本的发布范围。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class RolloutDTO extends ReleaseChangeDTO {
    @NotNull(message = "请填写发布比例")
    @Min(value = 1, message = "发布比例至少为1%")
    @Max(value = 100, message = "发布比例不能超过100%")
    private Integer rollout;
}
