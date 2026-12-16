package com.whim.plugins.apppackage.model.vo;

import lombok.Data;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 当前平台的分页结果和未受搜索条件影响的汇总。
 */
@Data
public class ReleasePageVO {
    private List<ReleaseVO> data;
    private int currentPage;
    private int total;
    private int size;
    private int pages;
    private ReleaseSummaryVO summary;
}
