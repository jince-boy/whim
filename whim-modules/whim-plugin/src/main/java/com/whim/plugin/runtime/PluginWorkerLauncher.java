package com.whim.plugin.runtime;

import com.whim.core.exception.ServiceException;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 从宿主发布包启动受操作系统限制的本地 Java 子进程，不继承业务配置和凭据。
 */
@Service
@Slf4j
public class PluginWorkerLauncher implements AutoCloseable {
    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");
    private static final Path JAVA_HOME = Path.of(System.getProperty("java.home"));
    private Path windowsRuntime;
    private long verifiedAt;
    private final PluginDevelopment development;

    /**
     * 独立命令始终运行受限进程。
     */
    public PluginWorkerLauncher() {
        this.development = null;
    }

    /**
     * 仅本机开发宿主装配开发配置。
     *
     * @param development 开发者主动指定的联调工程
     */
    @Autowired
    public PluginWorkerLauncher(java.util.Optional<PluginDevelopment> development) {
        this.development = development.orElse(null);
    }

    /**
     * 详情页仅验证内置运行器和系统隔离，不接触任何已安装插件的类。
     *
     * @return 启动异常提示，正常时为空
     */
    public synchronized String getWorkerIssue() {
        if (verifiedAt != 0 && System.nanoTime() - verifiedAt < TimeUnit.MINUTES.toNanos(5)) {
            return null;
        }
        try (PluginProcess process = start()) {
            JsonNode message = process.request(new HashMap<>(), System.nanoTime() + TimeUnit.SECONDS.toNanos(15));
            if ("ready".equals(message.path("type").asString(""))) {
                verifiedAt = System.nanoTime();
                return null;
            }
        } catch (ServiceException exception) {
            return exception.getMessage();
        } catch (IOException | RuntimeException | LinkageError exception) {
            log.warn("检查内置 Java 插件运行环境失败", exception);
        }
        if (WINDOWS) {
            return "内置 Java 运行器无法启动，请检查 Windows AppContainer、作业对象及临时目录权限";
        }
        return "内置 Java 运行器无法启动，请检查 Linux Landlock ABI 3、libseccomp.so.2 及临时目录权限";
    }

    /**
     * 启动不包含任何第三方代码的清单解释进程。
     *
     * @return 受限子进程
     * @throws IOException 系统隔离或启动失败
     */
    PluginProcess start() throws IOException {
        return start(null);
    }

    /**
     * 通过相同的系统隔离入口启动内置运行器，私有 JAR 仅在子进程完成隔离后加载。
     *
     * @param plugin 已校验的 Java 包，空值用于环境检查和声明式插件
     * @return 独占工作目录和通信管道的运行器
     * @throws IOException 准备运行资源或启动受限进程失败
     */
    PluginProcess start(JavaPluginPackage plugin) throws IOException {
        Path directory = Files.createTempDirectory("whim-worker-").toRealPath();
        WindowsPluginSandbox sandbox = null;
        boolean started = false;
        try {
            boolean debugging = plugin != null && development != null && development.canDebug(plugin.getDigest());
            if (debugging) {
                log.warn("正在以本机开发者权限调试已信任的作者工程，摘要={}，仅允许本人编写的代码", plugin.getDigest());
            } else if (WINDOWS) {
                sandbox = new WindowsPluginSandbox();
                sandbox.allowRead(directory, false);
            } else if (!"Linux".equals(System.getProperty("os.name"))) {
                throw new ServiceException("当前系统不支持 Java 插件进程隔离，请使用受支持的 Windows 或 Linux 环境");
            }
            try (InputStream resource = getClass().getResourceAsStream("/whim/worker.jar")) {
                if (resource == null) {
                    throw new ServiceException("应用包缺少内置插件运行器，请使用 Maven 构建完整后端");
                }
                Files.copy(resource, directory.resolve("worker.jar"));
            }
            if (plugin != null) {
                prepareFramework(directory);
                plugin.stage(directory);
            }
            // 只允许使用启动宿主的 Java 版本，不接受外部 JAVA_TOOL_OPTIONS 和应用的 classpath。
            List<String> options = new ArrayList<>(List.of("-Xmx192m", "-XX:MaxDirectMemorySize=32m",
                    "-XX:MaxMetaspaceSize=128m", "-XX:ReservedCodeCacheSize=64m", "-XX:ActiveProcessorCount=2",
                    "-XX:+UseSerialGC", "-XX:+DisableAttachMechanism", "-XX:-UsePerfData", "-XX:+ExitOnOutOfMemoryError",
                    "-Djava.awt.headless=true", "-Djava.io.tmpdir=.", "-Duser.home=.", "-Dfile.encoding=UTF-8"));
            PluginProcess process;
            if (sandbox != null) {
                options.add("--illegal-native-access=deny");
                if (plugin == null) {
                    options.addAll(List.of("-jar", "worker.jar"));
                } else {
                    options.addAll(List.of("-cp", "worker.jar;framework/*", "com.whim.plugin.worker.PluginWorker"));
                }
                process = sandbox.start(directory, getWindowsJava(sandbox), options);
            } else {
                options.addFirst(JAVA_HOME.resolve(WINDOWS ? "bin/java.exe" : "bin/java").toString());
                if (debugging) {
                    // 仅开发者在 JVM 命令行固定的自有代码可被 IDE 控制，归档和管理接口均不能开启此入口。
                    options.addAll(List.of("-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,quiet=y,address=127.0.0.1:5005",
                            "-cp", "worker.jar" + java.io.File.pathSeparator + "framework/*", "com.whim.plugin.worker.DevelopmentWorker"));
                } else {
                    if (plugin != null) {
                        // Linux 通过具名模块启动，显式解析类路径框架所需的默认 JDK 模块（含 JDBC）。
                        options.addAll(List.of("--add-modules=ALL-DEFAULT", "-cp", "framework/*"));
                    }
                    options.addAll(List.of("--illegal-native-access=deny", "--enable-native-access=com.whim.plugin.worker",
                            "--module-path", "worker.jar", "--module", "com.whim.plugin.worker/com.whim.plugin.worker.PluginWorker"));
                }
                ProcessBuilder builder = new ProcessBuilder(options).directory(directory.toFile())
                        .redirectError(ProcessBuilder.Redirect.DISCARD);
                builder.environment().clear();
                Process child = builder.start();
                process = new PluginProcess(child.toHandle(), directory, child.getInputStream(), child.getOutputStream(),
                        () -> {
                            try {
                                child.getInputStream().close();
                                child.getOutputStream().close();
                            } catch (IOException exception) {
                                log.debug("关闭插件进程管道失败，进程号={}", child.pid());
                            }
                        });
            }
            started = true;
            return process;
        } catch (LinkageError exception) {
            throw new IOException("本机缺少插件隔离所需的系统组件", exception);
        } finally {
            if (!started) {
                if (sandbox != null) {
                    sandbox.close();
                }
                FileSystemUtils.deleteRecursively(directory);
            }
        }
    }

    /**
     * 将随宿主构建的公共框架放在只读目录，避免插件声明的依赖影响可信启动阶段。
     *
     * @param directory 本次启动的独占目录
     * @throws IOException 公共框架缺失或写入失败
     */
    private void prepareFramework(Path directory) throws IOException {
        Path framework = Files.createDirectory(directory.resolve("framework"));
        try (InputStream resource = getClass().getResourceAsStream("/whim/worker-framework.jar")) {
            if (resource == null) {
                throw new IOException("缺少内置运行器框架，请重新构建完整后端");
            }
            try (ZipInputStream libraries = new ZipInputStream(resource)) {
                ZipEntry library;
                while ((library = libraries.getNextEntry()) != null) {
                    String name = library.getName();
                    if (!name.contains("/") && !name.contains("\\") && name.endsWith(".jar")) {
                        Files.copy(libraries, framework.resolve(name));
                    }
                }
            }
        }
    }

    /**
     * 用户目录内的 JDK 通常不允许 AppContainer 读取，仅复制运行文件，绝不放宽原 JDK 的权限。
     *
     * @param sandbox 首次启动时配置运行文件权限的隔离环境
     * @return 宿主专用只读 Java 可执行文件
     * @throws IOException 无法准备 Java 文件
     */
    private synchronized Path getWindowsJava(WindowsPluginSandbox sandbox) throws IOException {
        if (windowsRuntime == null) {
            Path directory = Files.createTempDirectory("whim-java-").toRealPath();
            try {
                sandbox.allowRead(directory, true);
                for (String name : List.of("bin", "conf", "lib")) {
                    Path source = JAVA_HOME.resolve(name);
                    try (Stream<Path> files = Files.walk(source)) {
                        for (Path file : files.toList()) {
                            // 运行器不分发编译工具、源码、监控密码或自定义管理配置。
                            String fileName = file.getFileName().toString();
                            if (fileName.equals("src.zip") || file.startsWith(source.resolve("management"))
                                    || "bin".equals(name) && Files.isRegularFile(file)
                                    && !fileName.equals("java.exe") && !fileName.endsWith(".dll")) {
                                continue;
                            }
                            Path target = directory.resolve(JAVA_HOME.relativize(file));
                            if (Files.isDirectory(file)) {
                                Files.createDirectory(target);
                            } else {
                                Files.copy(file, target);
                            }
                        }
                    }
                }
                windowsRuntime = directory;
            } finally {
                if (windowsRuntime == null) {
                    FileSystemUtils.deleteRecursively(directory);
                }
            }
        }
        return windowsRuntime.resolve("bin/java.exe");
    }

    /**
     * 在所有插件进程退出后释放宿主创建的临时运行文件。
     */
    @PreDestroy
    @Override
    public synchronized void close() {
        if (windowsRuntime != null) {
            try {
                FileSystemUtils.deleteRecursively(windowsRuntime);
            } catch (IOException exception) {
                log.warn("清理插件运行文件失败，目录={}", windowsRuntime, exception);
            }
            windowsRuntime = null;
        }
    }
}
