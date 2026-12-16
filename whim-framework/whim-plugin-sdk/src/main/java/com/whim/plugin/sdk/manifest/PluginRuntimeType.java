package com.whim.plugin.sdk.manifest;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Set;

import static com.whim.plugin.sdk.PluginCapability.EMPLOYEE_SUMMARY_READ;
import static com.whim.plugin.sdk.PluginCapability.ORGANIZATION_READ;
import static com.whim.plugin.sdk.PluginCapability.PLUGIN_FILES;
import static com.whim.plugin.sdk.PluginCapability.PLUGIN_PUBLIC;
import static com.whim.plugin.sdk.PluginCapability.PLUGIN_STORAGE;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 平台支持的运行方式、API 版本和安装能力。版本协商取双方支持的最高版本。
 */
@Getter
@RequiredArgsConstructor
public enum PluginRuntimeType {
    /** 只有 JavaScript 页面的可信包。 */
    NATIVE_PAGE(Set.of(3), Set.of()),
    /** Java 入口，可同时包含 JavaScript 页面。 */
    JAVA(Set.of(3), Set.of(ORGANIZATION_READ.getCode(), EMPLOYEE_SUMMARY_READ.getCode(), PLUGIN_STORAGE.getCode(),
            PLUGIN_FILES.getCode(), PLUGIN_PUBLIC.getCode()));

    private final Set<Integer> apiVersions;
    private final Set<String> capabilities;

    /**
     * 按入口判断运行方式，加载前须核验官方来源或确认第三方运行风险。
     *
     * @param hasBackend 是否声明 Java 入口
     * @param frontendEntry 前端入口，纯后端插件可为空
     * @return 运行方式
     */
    public static PluginRuntimeType getRuntimeType(boolean hasBackend, String frontendEntry) {
        if (hasBackend) {
            return JAVA;
        }
        if (frontendEntry == null || !frontendEntry.endsWith(".js")) {
            throw new IllegalArgumentException("插件缺少原生入口");
        }
        return NATIVE_PAGE;
    }

    /**
     * 选取双方支持的最高 API 版本，避免将超出整数范围的清单版本截断后误判。
     *
     * @param requested 清单中声明的平台版本
     * @return 共同支持的最高版本，无共同版本时返回零
     */
    public int getApiVersion(Collection<BigDecimal> requested) {
        return apiVersions.stream().filter(version -> requested.stream()
                        .anyMatch(candidate -> candidate.compareTo(BigDecimal.valueOf(version)) == 0))
                .mapToInt(Integer::intValue).max().orElse(0);
    }
}
