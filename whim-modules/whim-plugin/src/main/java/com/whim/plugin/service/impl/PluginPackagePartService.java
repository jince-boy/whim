package com.whim.plugin.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.exception.ServiceException;
import com.whim.plugin.mapper.PluginPackagePartMapper;
import com.whim.plugin.model.entity.PluginPackagePart;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.apache.commons.codec.digest.DigestUtils;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 在安装事务中按顺序保存原始 ZIP，限制单次数据库写入大小。
 */
@Service
public class PluginPackagePartService extends ServiceImpl<PluginPackagePartMapper, PluginPackagePart> {

    /**
     * 清空指定版本的 ZIP 内容并删除分块记录。
     *
     * @param installationId 安装记录主键
     */
    public void deletePackageParts(Long installationId) {
        List<Long> ids = lambdaQuery().select(PluginPackagePart::getId)
                .eq(PluginPackagePart::getInstallationId, installationId).list().stream()
                .map(PluginPackagePart::getId).toList();
        if (!ids.isEmpty()) {
            // 逻辑删除仍保留行，先清空二进制内容，再使用批量删除填充审计字段。
            lambdaUpdate().eq(PluginPackagePart::getInstallationId, installationId)
                    .set(PluginPackagePart::getContent, new byte[0]).update(new PluginPackagePart());
            if (!removeByIds(ids)) {
                throw new ServiceException("删除插件安装包分块失败");
            }
        }
    }

    /**
     * 重组并核对已安装 ZIP，仅取运行器声明的文本资源。
     *
     * @param id 安装记录主键
     * @param digest 已安装归档摘要
     * @param paths 要读取的包内路径
     * @return 包内资源文本
     */
    public Map<String, String> getRuntimeResources(Long id, String digest, Set<String> paths) {
        try {
            Path archive = getVerifiedArchive(id, digest);
            try {
                Map<String, String> resources = new HashMap<>();
                try (ZipFile zip = new ZipFile(archive.toFile())) {
                    for (String path : paths) {
                        ZipEntry entry = zip.getEntry(path);
                        if (entry == null || entry.isDirectory() || entry.getSize() > 262144) {
                            throw new IllegalArgumentException("缺少运行资源或资源超过 256 KiB：" + path);
                        }
                        try (InputStream input = zip.getInputStream(entry)) {
                            resources.put(path, new String(input.readNBytes(262144), StandardCharsets.UTF_8));
                        }
                    }
                }
                return resources;
            } finally {
                Files.deleteIfExists(archive);
            }
        } catch (IOException exception) {
            throw new ServiceException("读取已安装插件包失败", exception);
        }
    }

    /**
     * 重组安装包并核对摘要，调用者负责删除临时文件。
     *
     * @param id 安装记录主键
     * @param digest 预期 SHA-256
     * @return 已验证的 ZIP
     * @throws IOException 无法读取或写入临时文件时抛出
     */
    public Path getVerifiedArchive(Long id, String digest) throws IOException {
        Path archive = Files.createTempFile("whim-enable-", ".zip");
        boolean verified = false;
        try {
            try (OutputStream output = Files.newOutputStream(archive)) {
                int next = 0;
                List<PluginPackagePart> parts;
                do {
                    parts = lambdaQuery().eq(PluginPackagePart::getInstallationId, id)
                            .ge(PluginPackagePart::getPartNumber, next).lt(PluginPackagePart::getPartNumber, next + 8)
                            .orderByAsc(PluginPackagePart::getPartNumber).list();
                    for (PluginPackagePart part : parts) {
                        if (part.getPartNumber() != next++) {
                            throw new ServiceException("安装包分块不完整");
                        }
                        output.write(part.getContent());
                    }
                } while (parts.size() == 8);
            }
            try (InputStream input = Files.newInputStream(archive)) {
                if (!digest.equals(DigestUtils.sha256Hex(input))) {
                    throw new ServiceException("安装包摘要校验失败");
                }
            }
            verified = true;
            return archive;
        } finally {
            if (!verified) {
                Files.deleteIfExists(archive);
            }
        }
    }

    /**
     * 将安装包分块写入当前事务，任何一块失败均由调用方回滚整次安装。
     *
     * @param installationId 安装记录主键
     * @param path 已校验的原始归档
     */
    public void addPackageParts(Long installationId, Path path) {
        try (InputStream input = Files.newInputStream(path)) {
            List<PluginPackagePart> batch = new ArrayList<>(4);
            int number = 0;
            byte[] bytes;
            while ((bytes = input.readNBytes(256 * 1024)).length > 0) {
                PluginPackagePart part = new PluginPackagePart();
                part.setInstallationId(installationId);
                part.setPartNumber(number++);
                part.setContent(bytes);
                batch.add(part);
                if (batch.size() == 4) {
                    if (!saveBatch(batch)) {
                        throw new ServiceException("保存插件包分块失败");
                    }
                    batch.clear();
                }
            }
            if (!batch.isEmpty() && !saveBatch(batch)) {
                throw new ServiceException("保存插件包分块失败");
            }
        } catch (IOException exception) {
            throw new ServiceException("读取插件原始包失败", exception);
        }
    }
}
