package com.whim.plugins.apppackage.model.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 某一客户端平台的版本搜索与分页条件。
 */
@Data
public class ReleaseQueryDTO {
    @NotBlank(message = "请选择客户端平台")
    private String platform;

    @Size(max = 40, message = "版本关键词不能超过 40 个字符")
    private String keyword;

    @Min(value = 0, message = "版本状态无效")
    @Max(value = 2, message = "版本状态无效")
    private Integer status;

    @Min(value = 1, message = "页码须从 1 开始")
    private int pageNum = 1;

    @Min(value = 1, message = "每页至少 1 条")
    @Max(value = 100, message = "每页最多 100 条")
    private int pageSize = 10;
}
