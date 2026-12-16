package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 携带原始修订号的版本草稿修改请求。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ReleaseUpdateDTO extends ReleaseAddDTO {
    @NotNull(message = "请选择版本")
    private Long id;

    @NotNull(message = "缺少原修订号，请刷新页面")
    private Integer revision;
}
