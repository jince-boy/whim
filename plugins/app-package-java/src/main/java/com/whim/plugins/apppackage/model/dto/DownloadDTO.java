package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 平台下载条件。
 */
@Data
public class DownloadDTO {
    @NotNull
    @Pattern(regexp = "ANDROID|IOS|HARMONY|WINDOWS", message = "不支持该平台")
    private String platform;
}
