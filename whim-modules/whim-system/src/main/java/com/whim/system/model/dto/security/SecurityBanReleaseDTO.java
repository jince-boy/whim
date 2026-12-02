package com.whim.system.model.dto.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 提前解封参数。
 */
@Data
public class SecurityBanReleaseDTO {
    @NotNull(message = "封禁编号不能为空")
    private Long id;
    @NotBlank(message = "请填写解封原因")
    @Size(max = 255, message = "解封原因最多255字")
    private String releaseReason;
}
