package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 由宿主填入的真实附件。
 */
@Data
public class ReleaseAttachmentDTO {
    @NotNull
    @Pattern(regexp = "[0-9a-f]{32}")
    private String fileKey;
    @NotBlank
    @Size(max = 200)
    private String fileName;
    @NotNull
    @Min(1)
    private Long fileSize;
}
