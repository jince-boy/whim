package com.whim.plugin.sdk;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 输入字段、宿主派生值或前序查询结果的符号引用。
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class PluginValue {
    public static final PluginValue FILE_KEY = new PluginValue("_fileKey");
    public static final PluginValue FILE_NAME = new PluginValue("_fileName");
    public static final PluginValue NOW = new PluginValue("_now");
    public static final PluginValue NEXT_REVISION = new PluginValue("_nextRevision");
    public static final PluginValue OFFSET = new PluginValue("_offset");

    private final String reference;

    /**
     * 绑定声明中允许的参数类型，避免把普通字符串误作字段引用。
     *
     * @param value 参数值或符号引用
     * @return 交给宿主绑定的操作数
     */
    static Object bind(Object value) {
        return switch (value) {
            case null -> null;
            case Integer number -> number;
            case PluginValue expression -> expression.reference;
            default -> throw new IllegalArgumentException("操作参数仅支持字段引用、整数和空值");
        };
    }

    /**
     * 将本次请求的字段绑定为转义后的包含匹配值。
     *
     * @return 模糊匹配参数
     */
    public PluginValue contains() {
        if (!reference.matches("[a-z][a-zA-Z0-9]{0,63}")) {
            throw new IllegalArgumentException("仅输入字段能用于包含匹配");
        }
        return new PluginValue("~" + reference);
    }

    /**
     * 声明相等条件。
     *
     * @param right 比较目标
     * @return 在请求时由宿主判断的条件
     */
    public PluginCondition equalTo(Object right) {
        return new PluginCondition(this, "eq", right);
    }

    /**
     * 声明不相等条件。
     *
     * @param right 比较目标
     * @return 在请求时由宿主判断的条件
     */
    public PluginCondition notEqualTo(Object right) {
        return new PluginCondition(this, "ne", right);
    }

    /**
     * 声明小于条件。
     *
     * @param right 比较目标
     * @return 在请求时由宿主判断的条件
     */
    public PluginCondition lessThan(Object right) {
        return new PluginCondition(this, "lt", right);
    }

    /**
     * 声明小于或等于条件。
     *
     * @param right 比较目标
     * @return 在请求时由宿主判断的条件
     */
    public PluginCondition atMost(Object right) {
        return new PluginCondition(this, "le", right);
    }

    /**
     * 声明大于条件。
     *
     * @param right 比较目标
     * @return 在请求时由宿主判断的条件
     */
    public PluginCondition greaterThan(Object right) {
        return new PluginCondition(this, "gt", right);
    }

    /**
     * 声明大于或等于条件。
     *
     * @param right 比较目标
     * @return 在请求时由宿主判断的条件
     */
    public PluginCondition atLeast(Object right) {
        return new PluginCondition(this, "ge", right);
    }
}
