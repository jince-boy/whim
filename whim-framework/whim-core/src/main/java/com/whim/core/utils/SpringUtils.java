package com.whim.core.utils;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.aop.framework.AopContext;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * @author Jince
 * @date 2024/10/20
 * @description Spring 容器访问及事务同步工具。
 */
@Component
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class SpringUtils implements BeanFactoryPostProcessor, ApplicationContextAware {
    private static volatile ConfigurableListableBeanFactory beanFactory;
    private static volatile ApplicationContext applicationContext;

    /**
     * 保存当前容器的 Bean 工厂。
     *
     * @param beanFactory 当前容器的 Bean 工厂
     */
    @Override
    public void postProcessBeanFactory(@NonNull ConfigurableListableBeanFactory beanFactory) {
        SpringUtils.beanFactory = beanFactory;
    }

    /**
     * 保存当前应用上下文。
     *
     * @param applicationContext 当前应用上下文
     */
    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        SpringUtils.applicationContext = applicationContext;
    }

    /**
     * 获取已初始化的应用上下文。
     *
     * @return 当前应用上下文
     */
    public static ApplicationContext getApplicationContext() {
        ApplicationContext context = applicationContext;
        if (context == null) {
            throw new IllegalStateException("Spring 应用上下文尚未初始化。");
        }
        return context;
    }

    /**
     * 获取可按名称或类型查询 Bean 的工厂。
     *
     * @return 当前工厂或提供同等查询能力的应用上下文
     */
    public static ListableBeanFactory getBeanFactory() {
        ConfigurableListableBeanFactory factory = beanFactory;
        if (factory != null) {
            return factory;
        }
        return getApplicationContext();
    }

    /**
     * 获取当前应用的配置环境。
     *
     * @return Spring 环境
     */
    public static Environment getEnvironment() {
        return getApplicationContext().getEnvironment();
    }

    /**
     * 获取Bean实例
     *
     * @param name Bean Name
     * @return 一个以所给名称注册的Bean的实例
     */
    @SuppressWarnings("unchecked")
    public static <T> T getBean(String name) {
        return (T) getBeanFactory().getBean(name);
    }

    /**
     * 通过类型获取Bean实例
     *
     * @param tClass Bean Class
     * @return 一个以所给类型注册的Bean的实例
     */
    public static <T> T getBean(Class<T> tClass) {
        return getBeanFactory().getBean(tClass);
    }

    /**
     * 通过名称和类型获取Bean实例
     *
     * @param name   Bean Name
     * @param tClass Bean Class
     * @return 一个以所给名称和类型注册的Bean的实例
     */
    public static <T> T getBean(String name, Class<T> tClass) {
        return getBeanFactory().getBean(name, tClass);
    }

    /**
     * 检查是否包含指定名称的Bean
     *
     * @param name Bean Name
     * @return 如果包含则返回true，否则返回false
     */
    public static boolean containsBean(String name) {
        return getBeanFactory().containsBean(name);
    }

    /**
     * 检查指定名称的Bean是否为单例
     *
     * @param name Bean Name
     * @return 如果是单例则返回true，否则返回false
     */
    public static boolean isSingleton(String name) {
        return getBeanFactory().isSingleton(name);
    }

    /**
     * 获取指定名称的Bean的类型
     *
     * @param name Bean Name
     * @return Bean的类型，如果没有找到则返回null
     */
    public static Class<?> getType(String name) {
        return getBeanFactory().getType(name);
    }

    /**
     * 获取指定名称的Bean的别名
     *
     * @param name Bean Name
     * @return 一个包含Bean别名的数组
     */
    public static String[] getAliases(String name) {
        return getBeanFactory().getAliases(name);
    }

    /**
     * 获取当前AOP代理对象
     *
     * @param invoker 当前调用者
     * @return 当前AOP代理对象
     */
    public static <T> T getAopProxy(T invoker) {
        return getAopProxy();
    }

    /**
     * 获取当前方法调用对应的 AOP 代理。
     *
     * @param <T> 代理类型
     * @return 当前执行的代理对象
     */
    @SuppressWarnings("unchecked")
    public static <T> T getAopProxy() {
        return (T) AopContext.currentProxy();
    }

    /**
     * 获取当前激活的Spring Profile
     *
     * @return 一个包含当前激活的Profile的数组
     */
    public static String[] getActiveProfiles() {
        return getEnvironment().getActiveProfiles();
    }

    /**
     * 获取指定的环境属性值
     *
     * @param key 属性键
     * @return 属性值
     */
    public static String getRequiredProperty(String key) {
        return getEnvironment().getRequiredProperty(key);
    }

    /**
     * 按类型查找已注册的 Bean 名称。
     *
     * @param tClass 目标类型
     * @param <T> Bean 类型
     * @return 匹配的 Bean 名称
     */
    public static <T> String[] getBeanNames(Class<T> tClass) {
        return getBeanFactory().getBeanNamesForType(tClass);
    }

    /**
     * 在当前事务成功提交后执行操作，回滚时跳过。调用方必须已开启事务。
     *
     * @param action 提交后执行的操作
     */
    public static void runAfterCommit(Runnable action) {
        // 缺失事务边界时不能提前清理凭据或修改缓存。
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("提交后操作必须在活动事务中注册");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 仅在事务提交成功时调用注册的操作。
             */
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
