package com.whim.plugin.runtime.archive;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 校验 Java 包要求的公共 API 和宿主发行范围，独立于插件自身版本及 SDK 工件版本。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PluginCompatibility {
    private static final JsonNode PLATFORM = readPlatform();
    private static final Set<String> FIELDS = Set.of("apiVersion", "minHostVersion", "maxHostVersion");

    /**
     * 从当前构建读取版本，禁止以插件提供的资源或运行参数替换宿主版本。
     *
     * @return 宿主构建信息
     */
    private static JsonNode readPlatform() {
        try (InputStream input = PluginCompatibility.class.getResourceAsStream("/whim/plugin-platform.json")) {
            if (input == null) {
                throw new IllegalStateException("缺少宿主插件平台版本文件");
            }
            return JsonMapper.builder().build().readTree(input);
        } catch (IOException exception) {
            throw new IllegalStateException("读取宿主插件平台版本失败", exception);
        }
    }

    /**
     * 要求 API 主版本相同且宿主能力不低于声明，宿主范围为左闭右开。
     *
     * @param manifest 原始安装清单
     */
    static void validate(JsonNode manifest) {
        JsonNode compatibility = manifest.get("compatibility");
        String api = PLATFORM.required("apiVersion").asString();
        String host = PLATFORM.required("hostVersion").asString();
        if (compatibility == null || !compatibility.isObject() || !FIELDS.containsAll(compatibility.propertyNames())) {
            throw new IllegalArgumentException("请检查插件兼容性声明字段");
        }
        int[] required = getVersion(compatibility, "apiVersion");
        int[] current = getVersion(PLATFORM, "apiVersion");
        if (required[0] != current[0] || Arrays.compare(required, current) > 0) {
            throw new IllegalArgumentException("插件要求 API " + compatibility.get("apiVersion").asString()
                    + "，当前宿主 API 为 " + api);
        }
        int[] installed = getVersion(PLATFORM, "hostVersion");
        if (compatibility.has("minHostVersion") && Arrays.compare(installed, getVersion(compatibility, "minHostVersion")) < 0) {
            throw new IllegalArgumentException("当前宿主 " + host + " 低于插件最低要求 " + compatibility.get("minHostVersion").asString());
        }
        if (compatibility.has("maxHostVersion") && Arrays.compare(installed, getVersion(compatibility, "maxHostVersion")) >= 0) {
            throw new IllegalArgumentException("当前宿主 " + host + " 必须低于 " + compatibility.get("maxHostVersion").asString());
        }
    }

    /**
     * 按数字逐段比较版本，拒绝后缀、溢出及隐式类型转换。
     *
     * @param source 版本声明
     * @param field 版本字段
     * @return 主版本、次版本和修订号
     */
    static int[] getVersion(JsonNode source, String field) {
        JsonNode version = source.path(field);
        if (!version.isString() || !version.asString().matches("(?:0|[1-9][0-9]{0,8})(?:\\.(?:0|[1-9][0-9]{0,8})){2}")) {
            throw new IllegalArgumentException("插件版本字段 " + field + " 必须使用三段数字");
        }
        return parseVersion(version.asString());
    }

    /**
     * 依赖范围的两个边界均包含在内，包自身的三段版本已在归档入口校验。
     *
     * @param provider 依赖提供方的清单
     * @param dependency 使用方要求的版本范围
     * @return 是否符合依赖约束
     */
    public static boolean isCompatible(JsonNode provider, JsonNode dependency) {
        int[] version = parseVersion(provider.get("version").asString());
        return (!dependency.has("minVersion") || Arrays.compare(version, getVersion(dependency, "minVersion")) >= 0)
                && (!dependency.has("maxVersion") || Arrays.compare(version, getVersion(dependency, "maxVersion")) <= 0);
    }

    /**
     * 将已校验的三段数字版本转换为可逐项比较的整数。
     *
     * @param version 已校验的版本字符串
     * @return 主版本、次版本和修订号
     */
    private static int[] parseVersion(String version) {
        return Arrays.stream(version.split("[.]")).mapToInt(Integer::parseInt).toArray();
    }
}
