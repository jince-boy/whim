package com.whim.plugin.model.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Set;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 管理员选择的安装记录、目标状态及逐项授权。
 */
@Data
public class PluginActivationDTO {
    @NotNull
    private Long id;
    @NotNull
    private Boolean enabled;
    @NotNull
    @Size(max = 32)
    private Set<@NotBlank String> grants;

    /** 操作者明确接受风险后由页面绑定本次看到的第三方安装包，禁止跨版本复用确认。 */
    @Pattern(regexp = "[0-9a-f]{64}", message = "插件风险确认摘要格式错误")
    private String acceptedRiskSha256;

    /** 在线替换或跨包接回保留数据时，须确认原活动版本或原数据版本的摘要。 */
    @Pattern(regexp = "[0-9a-f]{64}", message = "待替换版本摘要无效")
    private String previousDigest;
}
