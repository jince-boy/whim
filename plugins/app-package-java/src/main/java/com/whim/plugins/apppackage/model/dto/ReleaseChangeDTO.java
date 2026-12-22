package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 版本状态变更的并发条件。
 */
@Data
public class ReleaseChangeDTO {
    @NotNull
    private Long id;
    @NotNull
    private Integer revision;
}
