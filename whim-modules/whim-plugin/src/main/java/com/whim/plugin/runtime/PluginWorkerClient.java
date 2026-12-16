package com.whim.plugin.runtime;

import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.plugin.database.PluginDatabaseSession;
import com.whim.plugin.model.dto.PluginOperationDTO;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.service.impl.PluginEmployeeService;
import com.whim.plugin.service.impl.PluginOrganizationService;
import com.whim.plugin.service.impl.PluginPackagePartService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 运行一次性隔离进程。宿主始终持有事务和调用身份，管道只接受有界的 JSON 消息。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PluginWorkerClient {
    private final PluginWorkerImage workerImage;
    private final PluginPackagePartService packages;
    private final PluginOrganizationService organization;
    private final PluginEmployeeService employees;
    private final AuthenticationContext authentication;
    private final Semaphore slots = new Semaphore(4);
    private final JsonMapper mapper = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    /**
     * 启用前在无账号、无数据库、无宿主能力的进程中校验 Mapper 和操作注册。
     *
     * @param plugin 已核验官方来源或已确认风险的安装记录
     * @param manifest 安装清单
     */
    public void preparePlugin(InstalledPlugin plugin, JsonNode manifest) {
        runWorker(plugin, Map.of("manifest", manifest), Set.of(), null);
    }

    /**
     * 仅传送当前操作必需的字段，匿名请求不传登录身份和组织能力。
     *
     * @param plugin 已锁定的活动版本
     * @param manifest 宿主已批准的清单
     * @param grants 当前版本已授予的能力
     * @param command 已鉴权的调用
     * @param file 本次上传的文件
     * @param session 当前操作的数据库会话，无数据库授权时为空
     * @return 操作结果
     */
    public JsonNode executePlugin(InstalledPlugin plugin, JsonNode manifest, Set<String> grants,
                                  PluginOperationDTO command, MultipartFile file, PluginDatabaseSession session) {
        Map<String, Object> request = new HashMap<>();
        request.put("manifest", manifest);
        request.put("operation", command.getOperation());
        request.put("input", command.getInput() == null ? mapper.createObjectNode() : command.getInput());
        request.put("grants", grants);
        if (!manifest.get("operations").get(command.getOperation()).has("public")) {
            request.put("userId", authentication.getUserId());
        }
        if (file != null) {
            if (session == null) {
                throw new AccessDeniedException("上传附件需要业务数据库授权");
            }
            request.putAll(session.addUpload(file));
        }
        return runWorker(plugin, request, grants, session);
    }

    /**
     * 从已校验的安装归档启动无网络、无宿主挂载的进程，所有交互共用总时间预算。
     *
     * @param plugin 安装版本
     * @param request 宿主构建的请求
     * @param grants 当前可访问的宿主服务
     * @param session 数据库会话
     * @return 受限进程的最终响应
     */
    private JsonNode runWorker(InstalledPlugin plugin, Map<String, Object> request, Set<String> grants,
                               PluginDatabaseSession session) {
        String image = workerImage.getImageId(!request.containsKey("operation"));
        if (!slots.tryAcquire()) {
            throw new ServiceException("插件执行资源繁忙，请稍后重试");
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        Process process = null;
        Path path = null;
        try {
            path = packages.getVerifiedArchive(plugin.getId(), plugin.getSha256());
            Path archive = path;
            // 不挂载插件目录、套接字或宿主配置，不允许由插件指定命令、镜像、环境或网络。
            process = new ProcessBuilder("docker", "run", "--rm", "-i", "--pull=never", "--network=none",
                    "--read-only", "--user=10001:10001", "--cap-drop=ALL", "--security-opt=no-new-privileges",
                    "--tmpfs=/tmp:rw,noexec,nosuid,nodev,size=320m", "--memory=640m", "--cpus=1",
                    "--pids-limit=80", "--log-driver=none", image).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            DataInputStream input = new DataInputStream(new BufferedInputStream(process.getInputStream()));
            DataOutputStream output = new DataOutputStream(new BufferedOutputStream(process.getOutputStream()));
            exchange(deadline, () -> {
                output.writeInt(Math.toIntExact(Files.size(archive)));
                Files.copy(archive, output);
                send(output, request);
                return null;
            });
            for (int count = 0; count < 32; count++) {
                JsonNode message = exchange(deadline, () -> {
                    int size = input.readInt();
                    if (size < 1 || size > 2_097_152) {
                        throw new IOException("插件响应长度无效");
                    }
                    byte[] bytes = new byte[size];
                    input.readFully(bytes);
                    return mapper.readTree(bytes);
                });
                String type = message.path("type").asString("");
                if ("result".equals(type) && message.has("data")) {
                    if (!process.waitFor(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS)
                            || process.exitValue() != 0) {
                        throw new IOException("插件未正常退出");
                    }
                    if (System.nanoTime() >= deadline) {
                        throw new TimeoutException("插件执行超过总时限");
                    }
                    return message.get("data");
                }
                if ("invalid".equals(type)) {
                    String reason = message.path("message").asString("");
                    throw new IllegalArgumentException(reason.isBlank() || reason.length() > 200 ? "插件请求无效" : reason);
                }
                if ("failure".equals(type)) {
                    throw new ServiceException("插件加载或执行失败，请检查映射及入口配置");
                }
                // 服务调用始终在原请求线程完成，隔离进程不能改变插件、操作、身份和授权。
                Object response = invokeService(type, message, grants, session);
                exchange(deadline, () -> {
                    send(output, response);
                    return null;
                });
            }
            throw new AccessDeniedException("插件调用宿主服务次数超限");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceException("插件执行已取消");
        } catch (IOException | ExecutionException | TimeoutException exception) {
            log.warn("插件隔离进程异常，安装记录={}，原因={}", plugin.getId(), exception.getClass().getSimpleName());
            throw new ServiceException("插件隔离进程不可用、通信失败或执行超时");
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
            slots.release();
            if (path != null) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException exception) {
                    log.warn("清理插件归档失败，安装记录={}", plugin.getId());
                }
            }
        }
    }

    /**
     * 按实际授权转发受限服务，拒绝隔离进程自行选择权限。
     *
     * @param type 消息种类
     * @param message 消息正文
     * @param grants 宿主实际授予的能力
     * @param session 宿主数据库会话
     * @return 宿主响应
     */
    private Object invokeService(String type, JsonNode message, Set<String> grants, PluginDatabaseSession session) {
        if ("sql".equals(type) && session != null) {
            return session.executeStatement(message);
        }
        if ("employees".equals(type) && grants.contains("employee.summary.read") && message.path("ids").isArray()
                && message.get("ids").size() <= 100) {
            return employees.getEmployeeSummariesByIds(message.get("ids").valueStream().map(JsonNode::asLong).toList());
        }
        if ("departments".equals(type) && grants.contains("organization.read")) {
            return organization.getDepartments(message.path("name").asString(null),
                    message.has("status") ? message.get("status").asInt() : null);
        }
        throw new AccessDeniedException("插件未获该宿主服务授权");
    }

    /**
     * 发送一条大小受限的响应。
     *
     * @param output 隔离进程输入
     * @param response 结果对象
     * @throws IOException 响应过大或管道关闭
     */
    private void send(DataOutputStream output, Object response) throws IOException {
        byte[] bytes = mapper.writeValueAsBytes(response);
        if (bytes.length > 2_097_152) {
            throw new IOException("宿主响应超过大小限制");
        }
        output.writeInt(bytes.length);
        output.write(bytes);
        output.flush();
    }

    /**
     * 将可能阻塞的管道读写限制在本次执行剩余时间内。
     *
     * @param deadline 本次调用的截止时间
     * @param transfer 只执行字节读写的任务
     * @param <T> 读取类型
     * @return 通信结果
     * @throws InterruptedException 请求中断
     * @throws ExecutionException 读写失败
     * @throws TimeoutException 总时间用尽
     */
    private <T> T exchange(long deadline, Callable<T> transfer)
            throws InterruptedException, ExecutionException, TimeoutException {
        FutureTask<T> task = new FutureTask<>(transfer);
        Thread.startVirtualThread(task);
        try {
            return task.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
        } finally {
            task.cancel(true);
        }
    }
}
