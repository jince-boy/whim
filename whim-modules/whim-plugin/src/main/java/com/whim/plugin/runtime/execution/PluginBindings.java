package com.whim.plugin.runtime.execution;

import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.plugin.sdk.PluginBridge;
import com.whim.plugin.sdk.PluginEndpoint;
import com.whim.plugin.sdk.PluginEventHandler;
import com.whim.plugin.sdk.PluginJob;
import com.whim.plugin.sdk.PluginSettings;
import com.whim.plugin.sdk.runtime.PluginAuthentication;
import lombok.RequiredArgsConstructor;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.scheduling.support.CronExpression;
import tools.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 绑定单个插件实例声明的任务、事件和服务，供调度器核对实例身份及调用范围。
 */
@RequiredArgsConstructor
public final class PluginBindings {
    final String digest;
    final Set<String> grants;
    final JsonNode declarations;
    private final ClassLoader loader;
    private final PluginAutomation automation;
    final Map<String, CronExpression> jobs = new HashMap<>();
    final Map<String, PluginJob> tasks = new HashMap<>();
    final Map<String, PluginEventHandler> subscribers = new HashMap<>();
    final Map<String, PluginEndpoint> endpoints = new HashMap<>();

    /**
     * 在子容器装配前注册配置和通信接口，离线检查期间只提供声明的默认配置。
     *
     * @param services 当前插件可见的宿主服务容器
     */
    public void registerServices(GenericApplicationContext services) {
        services.getBeanFactory().registerSingleton("pluginSettings", (PluginSettings) key -> {
            JsonNode settings = declarations.path("settings");
            if (key == null || !settings.has(key)) {
                throw new IllegalArgumentException("配置项没有在当前插件中声明");
            }
            return automation == null ? settings.get(key).get("default") : automation.getSetting(digest, settings, key);
        });
        services.getBeanFactory().registerSingleton("pluginBridge", new PluginBridge() {
            /**
             * 透传已声明的发布请求，宿主复核当前实例和事务。
             *
             * @param event 事件名
             * @param payload 事件正文
             */
            @Override
            public void publish(String event, JsonNode payload) {
                if (automation == null || !grants.contains("plugin.events")) {
                    throw new AccessDeniedException("未获准发布插件事件");
                }
                automation.publish(PluginBindings.this, event, payload);
            }

            /**
             * 请求依赖插件声明的专用接口。
             *
             * @param pluginId 目标插件
             * @param service 服务名
             * @param input 业务参数
             * @return 服务响应
             */
            @Override
            public JsonNode request(String pluginId, String service, JsonNode input) {
                if (automation == null || !grants.contains("plugin.services")) {
                    throw new AccessDeniedException("未获准调用插件服务");
                }
                return automation.request(PluginBindings.this, pluginId, service, input);
            }
        });
    }

    /**
     * 业务容器就绪后匹配扩展声明，全部成功后运行器才会发布此实例。
     *
     * @param context 插件自己的业务容器
     */
    public void bindExtensions(GenericApplicationContext context) {
        // 只装配明确声明、类型匹配的 Bean。检查时不运行任务、订阅或生命周期。
        declarations.path("jobs").properties().forEach(item -> {
            jobs.put(item.getKey(), CronExpression.parse(item.getValue().get("cron").asString()));
            tasks.put(item.getKey(), getExtension(context, item.getKey(), PluginJob.class));
        });
        declarations.path("subscriptions").propertyNames().forEach(name ->
                subscribers.put(name, getExtension(context, name, PluginEventHandler.class)));
        declarations.path("services").propertyNames().forEach(name ->
                endpoints.put(name, getExtension(context, name, PluginEndpoint.class)));
    }

    /**
     * 只接受当前插件子容器的同名扩展，装配出错时返回可以定位的声明。
     *
     * @param context 插件自己的业务容器
     * @param name 清单中的组件名称
     * @param contract SDK 扩展接口
     * @param <T> 扩展类型
     * @return 已匹配的插件组件
     */
    private <T> T getExtension(GenericApplicationContext context, String name, Class<T> contract) {
        if (!context.containsLocalBean(name) || !context.isTypeMatch(name, contract)) {
            throw new IllegalArgumentException("插件扩展 " + name + " 缺少同名 Spring Bean 或未实现 " + contract.getSimpleName());
        }
        return context.getBean(name, contract);
    }

    /**
     * 后台任务、事件和服务使用目标插件类加载器，不借用调用方的登录身份。
     *
     * @param action 专用业务回调
     * @param <T> 响应类型
     * @return 插件执行结果
     */
    <T> T invokeExtension(Supplier<T> action) {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        try {
            thread.setContextClassLoader(loader);
            return PluginAuthentication.invokeWithoutIdentity(action);
        } catch (RuntimeException | LinkageError exception) {
            throw new ServiceException("插件扩展执行失败", exception);
        } finally {
            thread.setContextClassLoader(previous);
        }
    }
}
