package com.whim.plugin.sdk;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 仅在开发者的 Maven 构建中使用，生成供打包工具读取的操作声明。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PluginCompiler {

    /**
     * 从开发工程加载插件入口，将操作和 SDK 对应的清单规范写入构建目录。
     *
     * @param args 入口类名、输出文件和工程版本
     * @throws ReflectiveOperationException 入口缺失或不能创建
     * @throws IOException 构建文件读写失败
     */
    public static void main(String[] args) throws ReflectiveOperationException, IOException {
        if (args.length != 3) {
            throw new IllegalArgumentException("请指定插件入口、输出文件和工程版本");
        }
        // 仅本地编译器解析开发工程的类。宿主安装及启用逻辑不调用此入口。
        WhimPlugin plugin = Class.forName(args[0]).asSubclass(WhimPlugin.class).getConstructor().newInstance();
        PluginOperationRegistry registry = new PluginOperationRegistry();
        plugin.start(registry);
        JsonMapper mapper = JsonMapper.builder().build();
        try (InputStream schema = PluginCompiler.class.getResourceAsStream("/META-INF/whim/plugin-manifest-v2.schema.json")) {
            if (schema == null) {
                throw new IllegalStateException("构建工具缺少清单规范");
            }
            Map<String, Object> backend = Map.of("version", args[2], "operations", registry.getOperations(),
                    "schema", mapper.readTree(schema));
            Files.write(Path.of(args[1]), mapper.writeValueAsBytes(backend));
        }
    }
}
