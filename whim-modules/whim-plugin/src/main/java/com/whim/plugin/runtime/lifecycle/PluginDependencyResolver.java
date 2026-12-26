package com.whim.plugin.runtime.lifecycle;

import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.runtime.JavaPluginRunner;
import com.whim.plugin.runtime.archive.PluginCompatibility;
import com.whim.plugin.service.IInstalledPluginService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 核对依赖的版本、服务与事件，按依赖顺序恢复运行。
 */
@Service
@RequiredArgsConstructor
public class PluginDependencyResolver {
    private final IInstalledPluginService installations;
    private final JavaPluginRunner runner;
    private final JsonMapper mapper;

    /**
     * 以目标状态校验完整依赖图，禁止在切换提供方时破坏调用方的约定。
     *
     * @param candidate 操作涉及的安装记录
     * @param enabled 操作后的启用状态
     */
    public void validateDependencies(InstalledPlugin candidate, boolean enabled) {
        Map<String, JsonNode> graph = new LinkedHashMap<>();
        for (InstalledPlugin item : getActivePlugins()) {
            if (!item.getPluginId().equals(candidate.getPluginId())) {
                graph.put(item.getPluginId(), mapper.readTree(item.getManifest()));
            }
        }
        if (enabled) {
            graph.put(candidate.getPluginId(), mapper.readTree(candidate.getManifest()));
        }
        for (Map.Entry<String, JsonNode> entry : graph.entrySet()) {
            JsonNode consumer = entry.getValue();
            for (Map.Entry<String, JsonNode> dependency : consumer.path("dependencies").properties()) {
                String id = dependency.getKey();
                JsonNode provider = graph.get(id);
                JsonNode spec = dependency.getValue();
                if (provider == null || !PluginCompatibility.isCompatible(provider, spec)
                        || spec.path("services").valueStream().anyMatch(service -> !provider.path("services").has(service.asString()))) {
                    throw new IllegalArgumentException("插件 " + entry.getKey() + " 依赖 " + id + " 的指定版本或服务，请先调整依赖关系");
                }
            }
            for (JsonNode subscription : consumer.path("subscriptions")) {
                JsonNode publisher = graph.get(subscription.get("pluginId").asString());
                if (publisher == null || !publisher.path("publishes").has(subscription.get("event").asString())) {
                    throw new IllegalArgumentException("插件 " + entry.getKey() + " 订阅的事件不可用");
                }
            }
        }
        getOrder(graph);
        if (enabled) {
            validateRunning(candidate);
        }
    }

    /**
     * 确认依赖的活动版本已成功发布，不能仅依据数据库启用标记。
     *
     * @param candidate 即将启动的版本
     */
    public void validateRunning(InstalledPlugin candidate) {
        JsonNode dependencies = mapper.readTree(candidate.getManifest()).path("dependencies");
        if (dependencies.isEmpty()) {
            return;
        }
        List<InstalledPlugin> providers = installations.lambdaQuery()
                .select(InstalledPlugin::getPluginId, InstalledPlugin::getSha256)
                .in(InstalledPlugin::getActivePluginId, dependencies.propertyNames()).list();
        if (providers.size() != dependencies.size() || providers.stream().anyMatch(item ->
                !runner.isRunning(item.getPluginId(), item.getSha256()))) {
            throw new IllegalArgumentException("请先启动此插件声明的全部依赖");
        }
    }

    /**
     * 按提供方在前、使用方在后的顺序返回归档。
     *
     * @return 需要恢复的 Java 插件
     */
    public List<InstalledPlugin> getRestoreOrder() {
        Map<String, InstalledPlugin> items = new LinkedHashMap<>();
        Map<String, JsonNode> graph = new LinkedHashMap<>();
        for (InstalledPlugin item : getActivePlugins()) {
            items.put(item.getPluginId(), item);
            graph.put(item.getPluginId(), mapper.readTree(item.getManifest()));
        }
        return getOrder(graph).stream().map(items::get).toList();
    }

    /**
     * 读取恢复与依赖核验需要的活动版本信息。
     *
     * @return 当前 Java 插件
     */
    private List<InstalledPlugin> getActivePlugins() {
        return installations.lambdaQuery().select(InstalledPlugin::getId, InstalledPlugin::getPluginId, InstalledPlugin::getManifest)
                .eq(InstalledPlugin::getEnabled, true).eq(InstalledPlugin::getPackageKind, "java").list();
    }

    /**
     * 逐批移除已满足前置条件的节点，没有进展即存在循环。
     *
     * @param graph 按插件标识索引的待排序清单
     * @return 启动顺序
     */
    private List<String> getOrder(Map<String, JsonNode> graph) {
        List<String> result = new ArrayList<>();
        while (!graph.isEmpty()) {
            List<String> ready = graph.entrySet().stream().filter(item -> item.getValue().path("dependencies")
                    .propertyNames().stream().noneMatch(graph::containsKey)).map(Map.Entry::getKey).toList();
            if (ready.isEmpty()) {
                throw new IllegalArgumentException("插件存在循环依赖：" + graph.keySet());
            }
            result.addAll(ready);
            ready.forEach(graph::remove);
        }
        return result;
    }
}
