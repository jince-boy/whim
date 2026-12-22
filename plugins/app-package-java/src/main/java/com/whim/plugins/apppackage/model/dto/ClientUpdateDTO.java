package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Min;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 客户端更新检查条件。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ClientUpdateDTO extends DownloadDTO {
    @NotNull
    @Min(0)
    private Integer versionCode;
}
