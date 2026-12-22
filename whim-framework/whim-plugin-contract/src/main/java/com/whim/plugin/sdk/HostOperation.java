package com.whim.plugin.sdk;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 标识由宿主开放的服务方法。仅注册可信契约文件声明的接口。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface HostOperation {
    /**
     * 指定插件版本必须被授予的唯一能力码。
     *
     * @return 宿主能力码
     */
    String value();
}
