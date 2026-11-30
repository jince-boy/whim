package com.whim.plugin.sdk.model.vo;

import lombok.Value;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 员工摘要能力允许返回的字段，此对象独立于宿主用户实体。
 */
@Value
public class EmployeeSummaryVO {

    /** 员工 ID。 */
    long id;

    /** 用于在插件页面展示的姓名。 */
    String displayName;
}
