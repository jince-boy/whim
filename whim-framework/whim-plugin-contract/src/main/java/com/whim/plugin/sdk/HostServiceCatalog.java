package com.whim.plugin.sdk;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.util.ClassUtils;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 从公共依赖的 Spring 导入文件发现服务，宿主与 SDK 按相同规则解析。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class HostServiceCatalog {
    /**
     * 读取受信任类路径上的契约，不解析插件上传的类名、方法名或参数类型。
     *
     * @return 每个授权码对应的唯一接口方法
     */
    public static Map<String, Method> getOperations() {
        ClassLoader loader = HostOperation.class.getClassLoader();
        Map<String, Method> methods = new LinkedHashMap<>();
        for (String name : ImportCandidates.load(HostOperation.class, loader)) {
            Class<?> contract = ClassUtils.resolveClassName(name, loader);
            if (!contract.isInterface() || !Modifier.isPublic(contract.getModifiers())) {
                throw new IllegalStateException("宿主插件服务必须声明公共接口：" + name);
            }
            for (Method method : contract.getDeclaredMethods()) {
                HostOperation operation = method.getAnnotation(HostOperation.class);
                if (operation == null) {
                    continue;
                }
                // 数据库和会话属于运行器内部协议，扩展服务不能占用这些名称。
                String code = operation.value();
                if (!Modifier.isAbstract(method.getModifiers()) || !code.matches("[a-z][a-zA-Z0-9.]{1,95}")
                        || code.startsWith("database.") || code.startsWith("session.")
                        || methods.putIfAbsent(code, method) != null) {
                    throw new IllegalStateException("宿主插件服务能力码无效或重复：" + code);
                }
            }
        }
        return Map.copyOf(methods);
    }
}
