package com.whim.plugins.apppackage.model.dto;

import com.whim.mybatisplus.model.dto.PageQueryDTO;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 软件包筛选条件。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ReleasePageDTO extends PageQueryDTO {
    @Pattern(regexp = "ANDROID|IOS|HARMONY|WINDOWS", message = "不支持该平台")
    private String platform;
    @Pattern(regexp = "DRAFT|PUBLISHED|WITHDRAWN")
    private String status;
    @Size(max = 64)
    private String versionName;
}
