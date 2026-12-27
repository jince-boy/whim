package com.whim.plugin.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.whim.file.handler.DownloadHandler;
import com.whim.plugin.model.entity.PluginAttachment;
import org.springframework.web.multipart.MultipartFile;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 管理插件业务附件的归属、存储和访问。
 */
public interface IPluginAttachmentService extends IService<PluginAttachment> {

    /**
     * 仅在插件的公开下载操作选定附件后，按归属核对业务附件索引。
     *
     * @param installationId 活动安装版本
     * @param key 附件标识
     * @return 附件索引
     */
    PluginAttachment getAttachment(Long installationId, String key);

    /**
     * 查询宿主允许单次上传的附件大小。
     *
     * @return 单文件上限字节数，关闭上传时为零
     */
    long getUploadLimit();

    /**
     * 在操作事务内保存业务附件，回滚时清除已上传的对象。
     *
     * @param installationId 已锁定的安装记录
     * @param file 当前账号提交的文件
     * @return 保存成功的附件索引
     */
    PluginAttachment addAttachment(Long installationId, MultipartFile file);

    /**
     * 按宿主保存的归属清理业务附件，保留个人附件及其他插件的文件。
     *
     * @param installationId 拥有业务附件的原始安装记录主键
     */
    void deleteBusinessAttachments(Long installationId);

    /**
     * 使用保存时的配置打开对象，忽略客户端传来的任何路径和平台。
     *
     * @param attachment 已完成授权检查的附件索引
     * @return 由响应端关闭的下载流
     */
    DownloadHandler openAttachment(PluginAttachment attachment);
}
