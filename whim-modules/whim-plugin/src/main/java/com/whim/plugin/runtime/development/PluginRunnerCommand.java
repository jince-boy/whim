package com.whim.plugin.runtime.development;

import com.whim.plugin.config.PluginRuntimeProperties;
import com.whim.plugin.runtime.JavaPluginRunner;
import com.whim.plugin.runtime.archive.JavaPluginPackage;
import com.whim.plugin.runtime.archive.PluginReleasePolicy;
import com.whim.plugin.runtime.execution.PluginExecution;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.Path;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 使用宿主的验包与装配规则离线检查源码工程产物。
 */
@Slf4j
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PluginRunnerCommand {

    /**
     * 验证归档、清单和上下文装配，不读取宿主配置或执行业务迁移。
     *
     * @param args 运行器标记、归档路径、摘要和检查标记
     * @return 退出状态，零表示检查通过
     */
    public static int run(String[] args) {
        try (PluginExecution execution = new PluginExecution(new PluginRuntimeProperties())) {
            if (args.length != 4 || !"--inspect".equals(args[3]) || !args[2].matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("请使用仓库根目录的 whim 命令检查插件");
            }
            JavaPluginPackage archive = JavaPluginPackage.read(Path.of(args[1]), args[2]);
            JavaPluginPackage.getPluginIcon(archive.getManifest());
            JavaPluginPackage.getLogoThumbnail(archive.getLogo());
            new PluginReleasePolicy().getManifest(archive);
            JavaPluginRunner.inspect(archive, execution);
            return 0;
        } catch (IOException | RuntimeException exception) {
            log.error("插件归档或上下文检查失败，原因={}", exception.getMessage());
            return 1;
        }
    }
}
