package com.whim.plugin.sdk;

import lombok.Getter;

import java.io.Serial;
import java.util.Objects;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 宿主拒绝插件调用时返回的错误，插件可按错误码处理。
 */
@Getter
public final class PluginCallException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final PluginErrorCode errorCode;

    /**
     * 使用宿主返回的错误码和中文说明构造调用异常。
     *
     * @param errorCode 可供插件判断的稳定错误码
     * @param message 面向开发者的错误说明
     */
    public PluginCallException(PluginErrorCode errorCode, String message) {
        super(message);
        this.errorCode = Objects.requireNonNull(errorCode, "插件调用错误码不能为空");
    }
}
