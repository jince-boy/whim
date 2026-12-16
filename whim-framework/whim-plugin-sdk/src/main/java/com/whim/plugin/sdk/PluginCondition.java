package com.whim.plugin.sdk;

import lombok.AccessLevel;
import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 只允许由 SDK 的比较方法创建的二元条件。
 */
@Getter(AccessLevel.PACKAGE)
public final class PluginCondition {
    private final List<Object> operands;

    /**
     * 保存两个已绑定的操作数和比较符。
     *
     * @param left 左侧引用
     * @param operator 比较符
     * @param right 右侧操作数
     */
    PluginCondition(PluginValue left, String operator, Object right) {
        // 条件允许和空值比较。
        operands = Arrays.asList(PluginValue.bind(left), operator, PluginValue.bind(right));
    }
}
