package com.whim.plugin.support;

import com.whim.core.exception.ServiceException;
import com.whim.core.utils.IdUtils;
import com.whim.plugin.config.PluginRuntimeProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 以插件标识和宿主生成的随机键隔离私有安装包附件。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class PluginAttachmentStore {
    private final PluginRuntimeProperties properties;

    /**
     * 在当前操作事务中保存上传文件，将可信的引用传给插件。
     *
     * @param pluginId 经安装清单验证的插件标识
     * @param file 操作者提交的附件
     * @return 宿主赋予的附件键和原始名称
     */
    public Map<String, String> addAttachment(String pluginId, MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null || name.isBlank() || name.length() > 200 || name.contains("/") || name.contains("\\")
                || name.chars().anyMatch(Character::isISOControl) || file.isEmpty() || file.getSize() > 200L * 1024 * 1024) {
            throw new IllegalArgumentException("附件文件名无效、内容为空或超过 200 MiB");
        }
        String key = IdUtils.uuid32();
        Path path = getAttachmentPath(pluginId, key);
        try {
            Files.createDirectories(path.getParent());
            // 私有文件写入和业务记录共用提交结果，失败上传由事务回调清理。
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                /**
                 * 清理没有随插件业务记录提交的附件。
                 *
                 * @param status 事务最终状态
                 */
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException exception) {
                            log.warn("清理未提交的插件附件失败，插件={}，附件={}", pluginId, key, exception);
                        }
                    }
                }
            });
            file.transferTo(path);
            return Map.of("_fileKey", key, "_fileName", name);
        } catch (IOException exception) {
            throw new ServiceException("保存插件附件失败", exception);
        }
    }

    /**
     * 定位指定插件自己的附件，排除外部路径及平台大小写冲突。
     *
     * @param pluginId 插件标识
     * @param key 宿主生成的附件键
     * @return 私有附件绝对路径
     */
    public Path getAttachmentPath(String pluginId, String key) {
        if (!key.matches("[0-9a-f]{32}")) {
            throw new IllegalArgumentException("插件附件标识无效");
        }
        return properties.getDirectory().toAbsolutePath().normalize()
                .resolve(HexFormat.of().formatHex(pluginId.getBytes(StandardCharsets.US_ASCII))).resolve(key);
    }

    /**
     * 在记录变更提交后清理已失去全部引用的私有附件。
     *
     * @param pluginId 插件标识
     * @param key 已失去引用的附件键
     */
    public void releaseAttachment(String pluginId, String key) {
        Path path = getAttachmentPath(pluginId, key);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 删除已提交业务数据不再使用的附件。
             */
            @Override
            public void afterCommit() {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException exception) {
                    log.warn("清理已解除引用的插件附件失败，插件={}，附件={}", pluginId, key, exception);
                }
            }
        });
    }
}
