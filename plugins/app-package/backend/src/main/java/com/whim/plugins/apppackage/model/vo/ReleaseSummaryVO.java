package com.whim.plugins.apppackage.model.vo;

import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 平台版本统计和当前具备分发条件的最高版本。
 */
@Data
public class ReleaseSummaryVO {
    private int total;
    private int drafts;
    private int published;
    private int withdrawn;
    private String currentName;
    private Integer currentCode;
}
