package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 草稿可修改字段。
 */
@Data
public class ReleaseDetailsDTO {
    @NotBlank
    @Size(max = 64)
    private String versionName;
    @NotNull
    @Min(0)
    private Integer minimumVersionCode;
    @NotBlank
    @Size(max = 2000)
    private String releaseNotes;
    @Valid
    private ReleaseAttachmentDTO attachment;
}
