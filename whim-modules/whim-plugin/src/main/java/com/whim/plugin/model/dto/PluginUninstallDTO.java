package com.whim.plugin.model.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 卸载指定版本，只有明确要求时才删除该版本管理的业务数据。
 */
@Data
public class PluginUninstallDTO {
    @NotNull(message = "安装记录不能为空")
    private Long id;

    @NotNull(message = "请选择是否保留插件数据")
    private Boolean keepData = true;
}
