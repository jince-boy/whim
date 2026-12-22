package com.whim.plugin.sdk.model.vo;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Value;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 不依赖宿主数据库实体的只读部门树节点，ID 使用字符串保持浏览器精度。
 */
@Value
public class PluginDepartment {

    String id;
    String name;
    List<PluginDepartment> children;

    /**
     * 创建部门树节点。
     *
     * @param id 部门 ID
     * @param name 部门名称
     * @param children 当前操作者有权查看的子部门
     */
    @JsonCreator
    public PluginDepartment(@JsonProperty("id") String id, @JsonProperty("name") String name,
                            @JsonProperty("children") List<PluginDepartment> children) {
        this.id = id;
        this.name = name;
        this.children = List.copyOf(children);
    }
}
