package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.Min;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 下载当前版本，可指定检查更新时的版本码避免版本错配。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class DownloadDTO extends ClientTargetDTO {
    @Min(value = 1, message = "指定的版本码至少为1")
    private Integer versionCode;
}
