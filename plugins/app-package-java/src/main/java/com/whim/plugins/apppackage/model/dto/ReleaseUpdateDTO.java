package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 修改现有草稿。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ReleaseUpdateDTO extends ReleaseDetailsDTO {
    @NotNull
    private Long id;
    @NotNull
    private Integer revision;
}
