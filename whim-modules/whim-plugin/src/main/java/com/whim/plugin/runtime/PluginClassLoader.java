package com.whim.plugin.runtime;

import org.springframework.core.SmartClassLoader;
import org.springframework.core.io.support.SpringFactoriesLoader;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 按活动版本隔离持久化缓存和 JSON 工具的静态配置，其余公共类型仍由宿主加载。
 */
final class PluginClassLoader extends URLClassLoader implements SmartClassLoader {
    /**
     * 加载插件及其私有依赖，公共框架只使用宿主发行的字节码。
     *
     * @param libraries 业务 JAR 及私有依赖
     */
    PluginClassLoader(URL[] libraries) {
        super(libraries, PluginClassLoader.class.getClassLoader());
    }

    /**
     * 告知 Spring 代理生成器不要在宿主的 Objenesis 缓存中保留可卸载的业务类型。
     *
     * @param type 要生成代理的目标类型
     * @return 是否随本次插件版本卸载
     */
    @Override
    public boolean isClassReloadable(Class<?> type) {
        return type.getClassLoader() == this;
    }

    /**
     * 关闭归档句柄，并仅移除当前版本的工厂索引，避免软引用长期占用堆外元空间。
     *
     * @throws IOException 归档关闭或索引清理失败
     */
    @Override
    public void close() throws IOException {
        super.close();
        // Spring 7.0 的工厂索引以加载器为软引用键，尚无按加载器清理的公开接口。
        // 只访问该版本的索引项。框架升级后若结构变化，由宿主记录清理告警并继续回收。
        try {
            Field cache = SpringFactoriesLoader.class.getDeclaredField("cache");
            if (!cache.trySetAccessible() || !(cache.get(null) instanceof Map<?, ?> factories)) {
                throw new IOException("Spring 工厂索引不可用");
            }
            factories.remove(this);
        } catch (ReflectiveOperationException exception) {
            throw new IOException("无法释放当前插件的 Spring 工厂索引", exception);
        }
    }

    /**
     * ReflectionKit、GlobalConfigUtils 等持有实体和会话工厂强引用，必须随实例一起回收。
     *
     * @param name 二进制类名
     * @param resolve 是否立即链接
     * @return 本实例或宿主定义的类型
     * @throws ClassNotFoundException 宿主缺失持久化框架类
     */
    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        // MyBatis 的 OGNL 方法缓存同样按 Class 强引用查询包装器，Spring Mapper 工厂需共用这套类型。
        // 只隔离有静态状态的工具及初始化器，保持公共自动配置类的类型身份稳定。
        if (!name.equals("com.whim.json.utils.JsonUtils") && !name.startsWith("com.whim.json.utils.JsonUtils$")
                && !name.startsWith("org.apache.ibatis.") && !name.startsWith("org.mybatis.spring.")
                && !name.startsWith("com.baomidou.mybatisplus.") && !name.startsWith("com.whim.mybatisplus.")
                && !name.equals(PluginPersistence.class.getName())) {
            return super.loadClass(name, resolve);
        }
        synchronized (getClassLoadingLock(name)) {
            Class<?> type = findLoadedClass(name);
            if (type == null) {
                // 不使用子加载器的 getResource，插件包不能替换宿主的权限、审计或 ORM 实现。
                try (InputStream input = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                    if (input == null) {
                        throw new ClassNotFoundException("缺少插件持久化组件：" + name);
                    }
                    byte[] bytes = input.readAllBytes();
                    type = defineClass(name, bytes, 0, bytes.length);
                } catch (IOException exception) {
                    throw new ClassNotFoundException("无法读取插件持久化组件：" + name, exception);
                }
            }
            if (resolve) {
                resolveClass(type);
            }
            return type;
        }
    }
}
