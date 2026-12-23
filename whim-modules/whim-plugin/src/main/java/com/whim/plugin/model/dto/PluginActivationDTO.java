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
    /** 仅保存权限时，enabled 表示打开详情时的状态，禁止顺带启停插件。 */
    private boolean grantsOnly;
    /** 列表开关只改变状态，启用时 grants 必须与服务器保存的选择一致。 */
    private boolean statusOnly;
    @NotNull
    @Size(max = 32)
    private Set<@NotBlank String> grants;

    /** 当前管理员首次同意时提交归档摘要，不跨账号、安装记录或归档复用。 */
    @Pattern(regexp = "[0-9a-f]{64}", message = "插件风险确认摘要格式错误")
    private String acceptedRiskSha256;

    /** 在线替换或跨包接回保留数据时，须确认原活动版本或原数据版本的摘要。 */
    @Pattern(regexp = "[0-9a-f]{64}", message = "待替换版本摘要无效")
    private String previousDigest;
}
