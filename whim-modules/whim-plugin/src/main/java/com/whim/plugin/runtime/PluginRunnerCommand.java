package com.whim.plugin.runtime;

import com.whim.core.exception.ServiceException;
import com.whim.plugin.config.PluginRuntimeProperties.JavaGrant;
import com.whim.plugin.config.PluginRuntimeProperties;
import com.whim.plugin.database.PluginMigrationService;
import com.whim.plugin.model.entity.InstalledPlugin;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 使用 Whim 发布包运行本地插件，不继承系统身份、应用配置或宿主数据源。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PluginRunnerCommand {

    /**
     * 执行本地运行器命令，统一以 UTF-8 输出业务结果和失败信息。
     *
     * @param args 运行器标记、归档、摘要及可选的操作与请求文件
     * @return 命令退出状态，零表示成功
     */
    public static int run(String[] args) {
        JsonMapper mapper = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
        try {
            execute(mapper, args);
            return 0;
        } catch (IOException | RuntimeException exception) {
            // 不打印解析器堆栈或原始授权文件，避免错误输出包含数据库口令。
            String reason = switch (exception) {
                case java.nio.file.NoSuchFileException ignored -> "找不到指定的归档、请求或授权文件";
                case IllegalArgumentException invalid -> invalid.getMessage();
                case ServiceException failure -> failure.getMessage();
                case IOException failure when failure.getClass() == IOException.class -> failure.getMessage();
                default -> "插件执行失败，请检查安装包、运行环境和请求文件";
            };
            if (reason == null || reason.isBlank() || reason.length() > 300) {
                reason = "插件运行器命令失败";
            }
            System.err.writeBytes(mapper.writeValueAsBytes(Map.of("status", "失败", "message", reason)));
            System.err.write('\n');
            System.err.flush();
            return 1;
        }
    }

    /**
     * 在明确授权的空开发库中复用正式迁移器，支持从上一份归档和独立库复制快照。
     *
     * @param mapper 命令编解码器
     * @param settings 仅本次命令持有的授权
     * @param args 本次命令参数
     * @param offset 准备命令所在位置
     * @return 首个操作的位置
     * @throws IOException 归档读取失败
     */
    private static int prepareDatabase(JsonMapper mapper, PluginRuntimeProperties settings, String[] args, int offset)
            throws IOException {
        if (offset != 5 || settings.getGrantDirectory() != null) {
            throw new IllegalArgumentException("开发库初始化仅使用 --grants 指定的本地逐包授权");
        }
        PluginReleasePolicy policy = new PluginReleasePolicy(settings);
        PluginMigrationService migrations = new PluginMigrationService(policy, mapper);
        JavaPluginPackage candidate = JavaPluginPackage.read(Path.of(args[1]), args[2].toLowerCase(Locale.ROOT));
        JsonNode manifest = policy.getManifest(candidate);
        if (manifest.get("migrations").isEmpty()) {
            throw new IllegalArgumentException("当前插件没有数据库迁移");
        }
        JavaGrant grant = policy.getGrant(candidate.getDigest(), Set.of("plugin.database"));
        if (grant.getDatabase() == null) {
            throw new IllegalArgumentException("命令行迁移需要明确指定候选数据库");
        }
        InstalledPlugin owner = null;
        int next = offset + 1;
        if (next < args.length && "--from".equals(args[next])) {
            if (next + 2 >= args.length) {
                throw new IllegalArgumentException("请同时提供上一版 ZIP 文件及摘要");
            }
            JavaPluginPackage previous = JavaPluginPackage.read(Path.of(args[next + 1]), args[next + 2].toLowerCase(Locale.ROOT));
            JsonNode history = policy.getManifest(previous);
            if (!history.get("pluginId").equals(manifest.get("pluginId")) || previous.getDigest().equals(candidate.getDigest())) {
                throw new IllegalArgumentException("升级演练须使用同一插件的另一份构建");
            }
            JavaGrant source = policy.getGrant(previous.getDigest(), Set.of("plugin.database"));
            owner = new InstalledPlugin();
            owner.setManifest(mapper.writeValueAsString(history));
            owner.setSha256(previous.getDigest());
            owner.setDatabaseIdentity(migrations.getIdentity(source.getDatabase()));
            next += 3;
        }
        migrations.prepare(candidate, grant, owner);
        return next;
    }

    /**
     * 执行有界的校验和操作序列，退出时关闭插件上下文。
     *
     * @param mapper 请求与响应的 JSON 编解码器
     * @param args 运行器命令参数
     * @throws IOException 归档、请求文件或结果写入失败
     */
    private static void execute(JsonMapper mapper, String[] args) throws IOException {
        PluginRuntimeProperties settings = new PluginRuntimeProperties();
        int firstOperation = 3;
        if (args.length >= 5 && "--grants".equals(args[3])) {
            // 仅显式传入的本地授权文件可以配置独立库，命令行不读取 Whim 的应用配置。
            try (InputStream input = Files.newInputStream(Path.of(args[4]))) {
                byte[] bytes = input.readNBytes(65537);
                if (bytes.length > 65536) {
                    throw new IllegalArgumentException("运行器授权文件不能超过 64 KiB");
                }
                try {
                    settings = mapper.readValue(bytes, PluginRuntimeProperties.class);
                } catch (tools.jackson.core.JacksonException exception) {
                    throw new IllegalArgumentException("运行器授权文件格式无效");
                }
            }
            if (settings == null || settings.getJavaGrants() == null
                    || !settings.getJavaGrants().containsKey(args[2].toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("授权文件未批准当前插件摘要");
            }
            firstOperation = 5;
        }
        if (args.length == 4 && "--inspect".equals(args[3])) {
            // 只对开发者指定并复算了摘要的本地包加载应用上下文，不启动 Web 端口。
            JavaPluginPackage archive = JavaPluginPackage.read(Path.of(args[1]), args[2].toLowerCase(Locale.ROOT));
            try (PluginContext context = new PluginContext(archive.getDigest(), archive.getOperations(),
                    new JavaGrant(), null, null)) {
                context.start(archive, null, false, true);
                write(mapper, Map.of("pluginId", archive.getManifest().get("pluginId").asString(),
                        "operations", archive.getOperations().size(), "status", "插件控制器装配通过"));
            } catch (RuntimeException exception) {
                Throwable failure = org.springframework.core.NestedExceptionUtils.getMostSpecificCause(exception);
                throw new ServiceException("插件装配失败，原因=" + failure.getClass().getSimpleName()
                        + "，" + org.apache.commons.lang3.StringUtils.left(failure.getMessage(), 180), exception);
            }
            return;
        }
        try (JavaPluginRunner runner = new JavaPluginRunner(settings, null, null)) {
            if (args.length == 1) {
                write(mapper, Map.of("status", "JVM 内插件加载器可用"));
                return;
            }
            if (args.length < 3 || args.length > firstOperation + 96) {
                throw new IllegalArgumentException("请提供插件 ZIP、SHA-256 和最多 32 组操作码及请求文件");
            }
            String digest = args[2].toLowerCase(Locale.ROOT);
            if (firstOperation < args.length && "--prepare".equals(args[firstOperation])) {
                // 必须显式指定授权和空候选库，普通的本地运行绝不隐式执行 DDL。
                firstOperation = prepareDatabase(mapper, settings, args, firstOperation);
            }
            String pluginId = runner.startPlugin(Path.of(args[1]), digest);
            long pid = runner.checkPlugin(pluginId, digest);
            write(mapper, Map.of("pluginId", pluginId, "pid", pid, "status", "已就绪"));
            int commands = 0;
            for (int index = firstOperation; index < args.length; index += 2) {
                if (++commands > 32 || index + 1 >= args.length) {
                    throw new IllegalArgumentException("操作数量超限或缺少请求文件");
                }
                if ("--replace".equals(args[index])) {
                    if (index + 2 >= args.length) {
                        throw new IllegalArgumentException("替换实例须指定候选包和摘要");
                    }
                    String candidate = args[index + 2].toLowerCase(Locale.ROOT);
                    try {
                        runner.replacePlugin(pluginId, digest, Path.of(args[index + 1]), candidate);
                    } catch (IOException | RuntimeException exception) {
                        write(mapper, Map.of("pluginId", pluginId, "pid", runner.checkPlugin(pluginId, digest),
                                "status", "候选版本未生效，原版本仍可用"));
                        throw exception;
                    }
                    digest = candidate;
                    pid = runner.checkPlugin(pluginId, digest);
                    write(mapper, Map.of("pluginId", pluginId, "pid", pid, "status", "已切换"));
                    index++;
                    continue;
                }
                try (InputStream input = Files.newInputStream(Path.of(args[index + 1]))) {
                    byte[] bytes = input.readNBytes(32769);
                    if (bytes.length > 32768) {
                        throw new IllegalArgumentException("本地请求文件不能超过 32 KiB");
                    }
                    JsonNode result = runner.invokePlugin(pluginId, digest, args[index], mapper.readTree(bytes));
                    write(mapper, Map.of("operation", args[index], "result", result));
                }
            }
            runner.stopPlugin(pluginId, digest);
            write(mapper, Map.of("pluginId", pluginId, "pid", pid, "status", "已停止"));
        }
    }

    /**
     * 将命令结果按行写到调用者的输出流，业务响应不写入宿主日志。
     *
     * @param mapper 输出编码器
     * @param result 本次执行结果
     * @throws IOException 写入输出流失败
     */
    private static void write(JsonMapper mapper, Map<String, Object> result) throws IOException {
        System.out.write(mapper.writeValueAsBytes(result));
        System.out.write('\n');
        System.out.flush();
    }
}
