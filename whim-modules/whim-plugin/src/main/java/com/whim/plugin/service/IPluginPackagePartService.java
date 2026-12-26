package com.whim.plugin.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.whim.plugin.model.entity.PluginPackagePart;
import com.whim.plugin.runtime.archive.JavaPluginPackage;

import java.io.IOException;
import java.nio.file.Path;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 保存、校验和删除插件安装包分块。
 */
public interface IPluginPackagePartService extends IService<PluginPackagePart> {

    /**
     * 重组安装包并核对摘要，返回可直接加载的归档快照。
     *
     * @param id 安装记录主键
     * @param digest 预期 SHA-256
     * @return 已验证的安装包快照
     * @throws IOException 无法读取或写入临时文件时抛出
     */
    JavaPluginPackage getVerifiedArchive(Long id, String digest) throws IOException;

    /**
     * 将安装包分块写入当前事务，任何一块失败均由调用方回滚整次安装。
     *
     * @param installationId 安装记录主键
     * @param path 已校验的原始归档
     */
    void addPackageParts(Long installationId, Path path);

    /**
     * 清空指定版本的 ZIP 内容并删除分块记录。
     *
     * @param installationId 安装记录主键
     */
    void deletePackageParts(Long installationId);
}
