package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 上架、下架或删除时校验操作者所见的修订号。
 */
@Data
public class ReleaseActionDTO {
    @NotNull(message = "请选择版本")
    private Long id;

    @NotNull(message = "缺少原修订号，请刷新页面")
    private Integer revision;
}
