package com.whim.plugin.sdk.model.vo;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 不依赖宿主数据库实体的只读部门树节点，ID 使用字符串保持浏览器精度。
 */
public final class PluginDepartment {

    private final String id;
    private final String name;
    private final List<PluginDepartment> children;

    /**
     * 创建部门树节点。
     *
     * @param id 部门 ID
     * @param name 部门名称
     * @param children 当前操作者有权查看的子部门
     */
    public PluginDepartment(String id, String name, List<PluginDepartment> children) {
        this.id = id;
        this.name = name;
        this.children = List.copyOf(children);
    }

    /**
     * 获取部门 ID。
     *
     * @return 部门 ID
     */
    public String getId() {
        return id;
    }

    /**
     * 获取部门名称。
     *
     * @return 部门名称
     */
    public String getName() {
        return name;
    }

    /**
     * 获取可见子部门。
     *
     * @return 不可变的子部门列表
     */
    public List<PluginDepartment> getChildren() {
        return children;
    }
}
