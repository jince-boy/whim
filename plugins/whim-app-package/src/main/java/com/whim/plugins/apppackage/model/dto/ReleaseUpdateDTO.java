package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 修改指定修订号的草稿。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ReleaseUpdateDTO extends ReleaseDetailsDTO {
    @NotNull(message = "请选择版本")
    private Long id;
    @NotNull(message = "缺少版本修订号")
    private Integer revision;
}
