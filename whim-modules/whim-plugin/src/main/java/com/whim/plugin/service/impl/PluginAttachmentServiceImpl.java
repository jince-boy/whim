package com.whim.plugin.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.core.utils.IdUtils;
import com.whim.file.FileStorageService;
import com.whim.file.handler.DownloadHandler;
import com.whim.file.model.MetaData;
import com.whim.plugin.mapper.PluginAttachmentMapper;
import com.whim.plugin.model.entity.PluginAttachment;
import com.whim.plugin.service.IPluginAttachmentService;
import com.whim.system.service.ISysFileService;
import jakarta.servlet.MultipartConfigElement;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 使用安装主键和随机标识隔离各插件的业务附件。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PluginAttachmentServiceImpl extends ServiceImpl<PluginAttachmentMapper, PluginAttachment>
        implements IPluginAttachmentService {
    private final FileStorageService storage;
    private final ISysFileService fileService;
    private final ObjectProvider<MultipartConfigElement> multipartConfig;

    /**
     * 仅在插件的公开下载操作选定附件后，按归属核对业务附件索引。
     *
     * @param installationId 活动安装版本
     * @param key 附件标识
     * @return 附件索引
     */
    @Override
    public PluginAttachment getAttachment(Long installationId, String key) {
        if (key == null || !key.matches("[0-9a-f]{32}")) {
            throw new IllegalArgumentException("附件标识无效");
        }
        PluginAttachment attachment = lambdaQuery().eq(PluginAttachment::getInstallationId, installationId)
                .eq(PluginAttachment::getFileKey, key).eq(PluginAttachment::getBusinessFile, true).one();
        // 业务附件标记防止旧个人文件被公开引用。
        if (attachment == null) {
            throw new AccessDeniedException("没有该附件的访问权限");
        }
        return attachment;
    }

    /**
     * 查询宿主允许单次上传的附件大小。
     *
     * @return 单文件上限字节数，关闭上传时为零
     */
    @Override
    public long getUploadLimit() {
        MultipartConfigElement multipart = multipartConfig.getIfAvailable();
        if (multipart == null) {
            return 0;
        }
        // 插件一次提交完整文件，除存储上限外还受宿主 multipart 配置约束，负值表示不限。
        long limit = fileService.getUploadLimit();
        if (multipart.getMaxFileSize() >= 0) {
            limit = Math.min(limit, multipart.getMaxFileSize());
        }
        return multipart.getMaxRequestSize() < 0 ? limit : Math.min(limit, multipart.getMaxRequestSize());
    }

    /**
     * 在操作事务内保存业务附件，回滚时清除已上传的对象。
     *
     * @param installationId 已锁定的安装记录
     * @param file 当前账号提交的文件
     * @return 保存成功的附件索引
     */
    @Override
    public PluginAttachment addAttachment(Long installationId, MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null || name.isBlank() || name.length() > 200 || name.contains("/") || name.contains("\\")
                || name.contains(":") || name.chars().anyMatch(Character::isISOControl)
                || file.isEmpty()) {
            throw new IllegalArgumentException("附件文件名无效或内容为空");
        }
        if (file.getSize() > getUploadLimit()) {
            throw new IllegalArgumentException("附件大小超过宿主上传上限");
        }
        // 同一安装的写入由宿主串行化，限制长期保留的附件数量。
        if (lambdaQuery().eq(PluginAttachment::getInstallationId, installationId).count() >= 100) {
            throw new AccessDeniedException("该安装版本已达到 100 个附件上限");
        }
        String key = IdUtils.uuid32();
        MetaData saved = storage.upload(file, builder -> builder.objectKey("plugins/" + installationId + "/" + key));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 清理没有随索引提交的存储对象。
             *
             * @param status 提交状态
             */
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    try {
                        storage.deleteFile(saved);
                    } catch (RuntimeException exception) {
                        log.warn("清理未提交的插件附件失败，安装记录={}，附件={}", installationId, key, exception);
                    }
                }
            }
        });
        PluginAttachment attachment = new PluginAttachment();
        attachment.setInstallationId(installationId);
        attachment.setFileKey(key);
        attachment.setFileName(name);
        attachment.setPlatform(saved.getPlatform());
        attachment.setConfigName(saved.getPlatformConfigName());
        attachment.setFileSize(saved.getFileSize());
        attachment.setBusinessFile(true);
        if (!save(attachment)) {
            throw new ServiceException("保存插件附件索引失败");
        }
        return attachment;
    }

    /**
     * 按宿主保存的归属清理业务附件，保留个人附件及其他插件的文件。
     *
     * @param installationId 拥有业务附件的原始安装记录主键
     */
    @Override
    public void deleteBusinessAttachments(Long installationId) {
        if (installationId == null) {
            return;
        }
        // 对象删除可重复执行。先删除全部文件，再随清理事务删除索引，失败时仍可按原键重试。
        for (PluginAttachment attachment : lambdaQuery().eq(PluginAttachment::getInstallationId, installationId)
                .eq(PluginAttachment::getBusinessFile, true).list()) {
            storage.deleteFile(builder -> builder.platform(attachment.getPlatform())
                    .platformConfigName(attachment.getConfigName())
                    .objectKey("plugins/" + installationId + "/" + attachment.getFileKey()));
        }
        lambdaUpdate().eq(PluginAttachment::getInstallationId, installationId)
                .eq(PluginAttachment::getBusinessFile, true).remove();
    }

    /**
     * 使用保存时的配置打开对象，忽略客户端传来的任何路径和平台。
     *
     * @param attachment 已完成授权检查的附件索引
     * @return 由响应端关闭的下载流
     */
    @Override
    public DownloadHandler openAttachment(PluginAttachment attachment) {
        return storage.download(builder -> builder.platform(attachment.getPlatform())
                .platformConfigName(attachment.getConfigName())
                .objectKey("plugins/" + attachment.getInstallationId() + "/" + attachment.getFileKey()));
    }
}
