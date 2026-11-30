package com.whim.plugin.support;

import com.whim.core.exception.ServiceException;
import com.whim.plugin.config.PluginRuntimeProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 使用有限数量的短时进程执行受限的私有数据库操作。
 */
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(PluginRuntimeProperties.class)
public class PluginSqlRuntime {
    private final PluginRuntimeProperties properties;
    private final JsonMapper mapper;
    private final Semaphore slots = new Semaphore(4);

    /**
     * 将宿主提供的参数、插件声明和私有数据传给受限运行器。
     *
     * @param request 运行请求
     * @return 操作结果和写入后的私有数据库
     */
    public JsonNode executeOperation(Map<String, Object> request) {
        if (!slots.tryAcquire()) {
            throw new ServiceException("插件运行器繁忙，请稍后重试");
        }
        Process process = null;
        Path script = null;
        try {
            script = Files.createTempFile("whim-sql-runtime-", ".py");
            try (InputStream source = new ClassPathResource("com/whim/plugin/runner.py").getInputStream()) {
                Files.copy(source, script, StandardCopyOption.REPLACE_EXISTING);
            }
            ProcessBuilder builder = "py".equals(properties.getPython())
                    ? new ProcessBuilder("py", "-3", "-I", script.toString())
                    : new ProcessBuilder(properties.getPython(), "-I", script.toString());
            process = builder.redirectError(ProcessBuilder.Redirect.DISCARD).start();
            Process worker = process;
            // 输入输出在虚拟线程中完成，读写管道和进程退出共用同一截止时间。
            FutureTask<byte[]> exchange = new FutureTask<>(() -> {
                try (OutputStream input = worker.getOutputStream()) {
                    input.write(mapper.writeValueAsBytes(request));
                }
                try (InputStream output = worker.getInputStream()) {
                    return output.readNBytes(4 * 1024 * 1024 + 1);
                }
            });
            Thread.startVirtualThread(exchange);
            byte[] bytes = exchange.get(8, TimeUnit.SECONDS);
            if (bytes.length == 0 || bytes.length > 4 * 1024 * 1024) {
                throw new ServiceException("插件运行器没有返回有效结果，请检查 Python 3.11 或更高版本及 sqlite3 支持");
            }
            JsonNode result = mapper.readTree(bytes);
            if (result.has("error")) {
                throw new IllegalArgumentException(result.get("error").asString());
            }
            return result;
        } catch (TimeoutException exception) {
            throw new ServiceException("插件操作超时", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceException("插件操作已中断", exception);
        } catch (IOException | ExecutionException exception) {
            throw new ServiceException("无法启动或访问插件运行器，请检查 Python 配置", exception);
        } finally {
            if (process != null) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
            slots.release();
            if (script != null) {
                try {
                    Files.deleteIfExists(script);
                } catch (IOException exception) {
                    script.toFile().deleteOnExit();
                }
            }
        }
    }
}
