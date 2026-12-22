package com.whim.plugin.sdk.model.vo;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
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

    /**
     * 从服务响应构造只读员工摘要。
     *
     * @param id 员工账号主键
     * @param displayName 可见姓名
     */
    @JsonCreator
    public EmployeeSummaryVO(@JsonProperty("id") long id, @JsonProperty("displayName") String displayName) {
        this.id = id;
        this.displayName = displayName;
    }
}
