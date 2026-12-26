package com.whim.plugin.runtime.development;

import com.whim.core.utils.IdUtils;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.runtime.JavaPluginRunner;
import com.whim.plugin.runtime.archive.JavaPluginPackage;
import com.whim.plugin.runtime.archive.PluginReleasePolicy;
import com.whim.plugin.service.IInstalledPluginService;
import com.whim.plugin.support.PluginLifecycleLock;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 仅在回环开发宿主监听启动命令指定的本地工程，永不覆盖正式安装包。
 */
@Slf4j
@Service
@Profile("dev & pluginLocal & !prod")
@RequiredArgsConstructor
public class PluginDevelopment {
    private final Environment environment;
    private final String trustedDigest = System.getProperty("whim.development.trustedDigest", "");
    private volatile String installedDigest;
    private final PluginReleasePolicy policy;
    private final JsonMapper mapper;
    private final PluginLifecycleLock locks;
    private final PlatformTransactionManager transactions;
    private final IInstalledPluginService installations;
    private final JavaPluginRunner runner;
    private final Path zip = Path.of(System.getProperty("whim.development.archive", ""));
    private JsonNode contract;
    private String processed;
    private String loaded;

    /**
     * 只允许开发者明确指定的工程或者已按契约复核的安装版本使用本机资源。
     *
     * @param digest 已核验的安装包摘要
     * @return 是否使用开发服务器
     */
    public boolean matches(String digest) {
        return trustedDigest.equals(digest) || digest.equals(installedDigest);
    }

    /**
     * 固定本次联调的工程和授权边界，后续任何构建都不能改变它们。
     *
     * @throws IOException 初始归档无法读取
     */
    @PostConstruct
    public void startWatching() throws IOException {
        if (!zip.isAbsolute() || !trustedDigest.matches("[a-f0-9]{64}")
                || !"127.0.0.1".equals(environment.getProperty("server.address"))
                || !"http://localhost:5173".equals(System.getProperty("whim.development.adminOrigin"))) {
            throw new IllegalArgumentException("开发模式仅允许回环监听、指定本机管理端和一个已确认的本地工程");
        }
        contract = policy.getManifest(JavaPluginPackage.read(zip, trustedDigest));
    }

    /**
     * 仅处理 CLI 构建成功后写入的完整摘要，装配失败时继续服务旧实例。
     */
    @Scheduled(fixedDelay = 1500)
    public void reloadPlugin() {
        Path marker = Path.of(zip + ".sha256");
        String id = contract.get("pluginId").asString();
        try {
            if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS) || Files.size(marker) > 512
                    || !Files.isRegularFile(zip, LinkOption.NOFOLLOW_LINKS)) {
                return;
            }
            String digest = Files.readString(marker).split(" ", 2)[0];
            if (!digest.matches("[a-f0-9]{64}") || digest.equals(processed)) {
                return;
            }
            processed = digest;
            JavaPluginPackage candidate = JavaPluginPackage.read(zip, digest);
            if (!contract.equals(policy.getManifest(candidate))) {
                log.warn("插件契约、版本或授权发生变化，请重新安装并确认后重启联调，插件={}", id);
                return;
            }
            locks.execute(id, () -> {
                String installed = new TransactionTemplate(transactions).execute(status -> reload(candidate, id));
                if (installed != null) {
                    loaded = digest;
                    installedDigest = installed;
                    log.info("本机插件已载入，插件={}，构建摘要={}", id, digest);
                }
                return installed;
            });
        } catch (IOException | RuntimeException | LinkageError exception) {
            log.error("本机插件重载失败，保留原运行版本，插件={}", id, exception);
        }
    }

    /**
     * 取得安装行独占锁后复核契约和授权，禁止自动安装、启用或执行迁移。
     *
     * @param candidate 本次构建
     * @param id 工程标识
     * @return 已绑定的安装摘要，尚未授权时为空
     */
    private String reload(JavaPluginPackage candidate, String id) {
        InstalledPlugin item = installations.lambdaQuery().eq(InstalledPlugin::getPluginId, id)
                .eq(InstalledPlugin::getEnabled, true).last("FOR UPDATE").one();
        if (item == null || !id.equals(item.getPluginId()) || !contract.equals(mapper.readTree(item.getManifest()))
                || !runner.isRunning(id, item.getSha256())) {
            log.info("请先在本机后台确认风险并启用具有相同契约的插件，插件={}", id);
            return null;
        }
        if (!Objects.equals(candidate.getDigest(), item.getSha256()) || loaded != null && !loaded.equals(candidate.getDigest())) {
            try {
                runner.reloadPlugin(candidate, item.getSha256());
            } catch (IOException exception) {
                throw new IllegalStateException("无法装配本地插件", exception);
            }
            // 改变授权批次以中止旧页面的迟到请求，仍沿用安装记录及其原始授权。
            if (!installations.lambdaUpdate().eq(InstalledPlugin::getId, item.getId())
                    .set(InstalledPlugin::getRuntimePage, IdUtils.uuid32()).update(new InstalledPlugin())) {
                throw new IllegalStateException("更新开发工作区失败");
            }
        }
        return item.getSha256();
    }
}
