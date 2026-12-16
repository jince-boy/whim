package com.whim.plugin.runtime;

import com.whim.core.exception.ServiceException;
import com.whim.plugin.config.PluginRuntimeProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 解析宿主预置的公共执行镜像，只允许按不可变 ID 启动运行器。
 */
@Service
@RequiredArgsConstructor
public class PluginWorkerImage {
    private static final String LOCAL_IMAGE = "whim-plugin-worker:api3";
    private static final Pattern IMAGE_ID = Pattern.compile("sha256:[0-9a-f]{64}");
    private static final Pattern PINNED_IMAGE = Pattern.compile("(?:[a-z0-9][a-z0-9./:_-]*@)?sha256:[0-9a-f]{64}");
    private final PluginRuntimeProperties properties;
    private final JsonMapper mapper;
    private volatile String resolvedId;

    /**
     * 在详情页探测运行环境，不读取安装包，也不执行任何插件代码。
     *
     * @return 环境异常的处理提示，正常时为空
     */
    public String getWorkerIssue() {
        try {
            inspectImage();
            return null;
        } catch (ServiceException exception) {
            return exception.getMessage();
        }
    }

    /**
     * 启用时重新确认镜像可用，业务调用复用当前宿主进程锁定的镜像 ID。
     *
     * @param preparing 是否正在启用插件
     * @return 本机镜像的完整 ID
     */
    public String getImageId(boolean preparing) {
        String current = resolvedId;
        return current == null || preparing ? inspectImage() : current;
    }

    /**
     * 只检查本地镜像。首次解析后固定镜像身份，标签变化不能替换运行中的执行器。
     *
     * @return 经过校验的镜像 ID
     */
    private synchronized String inspectImage() {
        String configured = properties.getWorkerImage();
        boolean automatic = configured == null || configured.isBlank();
        // 管理员显式指定摘要时严格使用该镜像，配置错误不能静默切换到本地标签。
        if (!automatic && !PINNED_IMAGE.matcher(configured).matches()) {
            throw new ServiceException("宿主指定的执行镜像摘要无效，请修正配置或清空配置以使用本地公共镜像");
        }
        String reference = resolvedId != null ? resolvedId : automatic ? LOCAL_IMAGE : configured;
        Process process = null;
        try {
            process = new ProcessBuilder("docker", "image", "inspect", "--format",
                    "{{.Id}} {{json .Config.Labels}}", reference).start();
            if (!process.waitFor(4, TimeUnit.SECONDS)) {
                throw new ServiceException("检查 Java 执行环境超时，请确认宿主 Docker 服务可用");
            }
            if (process.exitValue() != 0) {
                String error = new String(process.getErrorStream().readNBytes(4096), StandardCharsets.UTF_8);
                if (error.contains("No such image") || error.contains("No such object")) {
                    if (resolvedId != null) {
                        throw new ServiceException("宿主已锁定的执行镜像被移除，请恢复镜像或部署新版运行器后重启宿主");
                    }
                    throw new ServiceException(automatic
                            ? "宿主缺少公共执行镜像 whim-plugin-worker:api3，请部署一次 Java 插件运行器"
                            : "宿主找不到指定摘要的 Java 执行镜像，请检查镜像部署");
                }
                throw new ServiceException("宿主无法检查执行镜像，请确认 Docker 服务及访问权限");
            }
            String output = new String(process.getInputStream().readNBytes(8192), StandardCharsets.UTF_8).strip();
            String[] fields = output.split(" ", 2);
            if (fields.length != 2 || !IMAGE_ID.matcher(fields[0]).matches()
                    || resolvedId != null && !resolvedId.equals(fields[0])) {
                throw new ServiceException("宿主无法确认 Java 执行镜像的身份");
            }
            // 自动发现只接受平台构建的 API 3 标签，明确指定摘要的旧版执行器仍可使用。
            if (automatic && !"3".equals(mapper.readTree(fields[1]).path("com.whim.plugin.worker.api").asString(""))) {
                throw new ServiceException("本地执行镜像未声明支持插件 API 3，请更新宿主运行器");
            }
            resolvedId = fields[0];
            return resolvedId;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceException("检查 Java 执行环境时被中断");
        } catch (JacksonException exception) {
            throw new ServiceException("无法识别宿主执行镜像的版本信息");
        } catch (IOException exception) {
            throw new ServiceException("宿主无法调用 Docker，请检查运行环境及命令路径");
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }
}
