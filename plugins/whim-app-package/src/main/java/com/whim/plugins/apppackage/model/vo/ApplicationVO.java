package com.whim.plugins.apppackage.model.vo;

import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 应用目录项。
 */
@Data
public class ApplicationVO {
    private Long id;
    private String appCode;
    private String name;
    private Integer revision;
}
