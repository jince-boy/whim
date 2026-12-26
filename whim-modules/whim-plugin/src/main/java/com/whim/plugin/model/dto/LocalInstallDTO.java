package com.whim.plugin.model.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

/**
 * @author Jince
 * @date 2026/12/23
 * @description 管理员上传的第三方插件包与本次安装风险确认。
 */
@Data
public class LocalInstallDTO {
    @NotNull(message = "请选择插件安装包")
    private MultipartFile file;

    @AssertTrue(message = "请先确认第三方插件运行风险")
    private boolean acceptRisk;

    /** 风险确认只对管理员预览过的同一份归档生效。 */
    @NotNull(message = "请先预览并确认安装包摘要")
    @Pattern(regexp = "[0-9a-f]{64}", message = "安装包摘要格式不正确")
    private String sha256;
}
