package com.whim.plugins.apppackage.model.dto;

import com.whim.mybatisplus.model.dto.PageQueryDTO;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 按应用、平台和渠道分页查询发行版本。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ReleasePageDTO extends PageQueryDTO {
    @NotBlank(message = "请填写应用标识")
    @Pattern(regexp = "[a-z][a-z0-9_-]{0,31}", message = "应用标识需以小写字母开头，最多32位，可包含数字、下划线和短横线")
    private String appCode = "default";
    @Pattern(regexp = "ANDROID|IOS|HARMONY|WINDOWS|MACOS|LINUX", message = "不支持该客户端平台")
    private String platform;
    @Pattern(regexp = "stable|beta", message = "发布渠道无效")
    private String channel;
    @Pattern(regexp = "DRAFT|PUBLISHED|WITHDRAWN", message = "版本状态无效")
    private String status;
    @Size(max = 64, message = "版本名称最多64个字符")
    private String versionName;
}
