package com.whim.plugin.sdk.service;

import com.whim.plugin.sdk.HostOperation;
import com.whim.plugin.sdk.model.vo.EmployeeSummaryVO;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 查询操作者有权查看的员工摘要。
 */
@FunctionalInterface
public interface EmployeeService {

    /**
     * 按首次出现顺序返回可见员工，省略无权访问和不存在的账号。
     *
     * @param employeeIds 一次至多 200 个账号主键
     * @return 去重后的员工主键和姓名
     */
    @HostOperation("employee.summary.read")
    List<EmployeeSummaryVO> getEmployeeSummariesByIds(List<Long> employeeIds);
}
