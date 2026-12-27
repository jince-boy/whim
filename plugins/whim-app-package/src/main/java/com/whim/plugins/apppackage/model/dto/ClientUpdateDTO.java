package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 检查指定客户端版本的更新。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ClientUpdateDTO extends ClientTargetDTO {
    @NotNull(message = "请填写当前版本码")
    @Min(value = 0, message = "当前版本码不能小于0")
    private Integer versionCode;
}
