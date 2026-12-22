package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Min;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 提交新草稿。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ReleaseAddDTO extends ReleaseDetailsDTO {
    @NotNull
    @Pattern(regexp = "ANDROID|IOS|HARMONY|WINDOWS", message = "不支持该平台")
    private String platform;
    @NotNull
    @Min(1)
    private Integer versionCode;
}
