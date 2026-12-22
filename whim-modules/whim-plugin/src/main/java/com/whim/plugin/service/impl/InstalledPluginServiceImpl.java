package com.whim.plugin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.core.utils.BeanConvertUtils;
import com.whim.mybatisplus.model.dto.PageQueryDTO;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.plugin.database.PluginDatabaseGateway;
import com.whim.plugin.database.PluginDatabasePolicy;
import com.whim.plugin.mapper.InstalledPluginMapper;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.vo.InstalledPluginDetailVO;
import com.whim.plugin.model.vo.InstalledPluginVO;
import com.whim.plugin.runtime.PluginWorkerLauncher;
import com.whim.plugin.runtime.JavaPluginPackage;
import com.whim.plugin.runtime.JavaPluginRunner;
import com.whim.plugin.runtime.PluginReleasePolicy;
import com.whim.plugin.runtime.PluginSite;
import com.whim.plugin.service.IInstalledPluginService;
import com.whim.plugin.support.PluginPackageReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipInputStream;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 校验插件包并原子保存安装记录和包内容。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InstalledPluginServiceImpl extends ServiceImpl<InstalledPluginMapper, InstalledPlugin>
        implements IInstalledPluginService {
    private final PluginPackagePartService partService;
    private final PluginDatabasePolicy policy;
    private final PluginDatabaseGateway gateway;
    private final PluginWorkerLauncher workerLauncher;
    private final PluginReleasePolicy releases;
    private final JavaPluginRunner javaRunner;
    private final PluginSite site;
    private final PluginCatalogService catalog;
    private final PlatformTransactionManager transactionManager;
    private final JsonMapper jsonMapper;

    /**
     * 按安装时间、主键倒序读取安装记录，列表查询只选取展示字段。
     *
     * @param query 分页参数
     * @return 插件安装分页
     */
    @Override
    public PageDataVO<InstalledPluginVO> getInstalledPluginPage(PageQueryDTO query) {
        LambdaQueryWrapper<InstalledPlugin> conditions = new LambdaQueryWrapper<InstalledPlugin>()
                .select(InstalledPlugin::getId, InstalledPlugin::getPluginId, InstalledPlugin::getVersion,
                        InstalledPlugin::getName, InstalledPlugin::getSha256, InstalledPlugin::getPackageSize,
                        InstalledPlugin::getEnabled, InstalledPlugin::getGrantedCapabilityCount, InstalledPlugin::getCreateTime,
                        InstalledPlugin::getPackageKind, InstalledPlugin::getDataOwner, InstalledPlugin::getTablePrefix,
                        InstalledPlugin::getDatabaseIdentity)
                .orderByDesc(InstalledPlugin::getCreateTime, InstalledPlugin::getId);
        Map<String, String> digests = catalog.getOfficialDigests();
        return new PageDataVO<>(page(query.<InstalledPlugin>getPage(), conditions)
                .convert(plugin -> getInstallationInfo(plugin, digests)));
    }

    /**
     * 读取安装元数据和该版本声明的操作、能力申请。
     *
     * @param id 安装记录主键
     * @return 安装详情
     */
    @Override
    public InstalledPluginDetailVO getInstalledPluginById(Long id) {
        InstalledPlugin plugin = getById(id);
        if (plugin == null) {
            throw new IllegalArgumentException("插件安装记录不存在");
        }
        boolean javaPackage = "java".equals(plugin.getPackageKind());
        JsonNode manifest = javaPackage ? releases.getInstalledManifest(plugin) : jsonMapper.readTree(plugin.getManifest());
        List<String> issues = new ArrayList<>();
        String databaseIssue = null;
        // 只检查宿主环境和已批准的业务表。未经管理员确认，不导入插件类或启动其代码。
        InstalledPlugin current = lambdaQuery().eq(InstalledPlugin::getActivePluginId, plugin.getPluginId())
                .eq(InstalledPlugin::getEnabled, true).one();
        String previousDigest = javaPackage && current != null && !plugin.getEnabled() ? current.getSha256() : null;
        String retainedVersion = null;
        if (!plugin.getEnabled() && current != null && !(javaPackage && "java".equals(current.getPackageKind()))) {
            issues.add("该插件已有其他版本在运行，请先停用旧版本");
        }
        if (javaPackage) {
            if (current == null) {
                InstalledPlugin owner = baseMapper.getUninstalledDataOwner(plugin.getPluginId(), false);
                if (owner != null && "purging".equals(owner.getDataState())) {
                    issues.add("上次卸载的数据尚未清理完成，请检查后台日志并重启后重试");
                } else if (owner != null) {
                    retainedVersion = owner.getVersion();
                    // 相同标识不能证明新包可信。跨包接管需像在线升级一样确认数据来源。
                    if (!owner.getSha256().equals(plugin.getSha256())) {
                        previousDigest = owner.getSha256();
                    }
                }
            }
            // 保留旧安装记录与业务数据，用户可直接切换到新版本。
            if (!manifest.path("pages").isEmpty() && !manifest.path("capabilities").has("plugin.frontend")) {
                issues.add("此版本使用旧页面入口，请安装原生页面版本后切换，原业务数据会在升级时迁移");
            }
            String issue = workerLauncher.getWorkerIssue();
            if (issue != null) {
                issues.add(issue);
            }
            try {
                if (!manifest.path("pages").isEmpty()) {
                    site.getOrigin(plugin.getSha256());
                }
            } catch (IllegalArgumentException exception) {
                issues.add(exception.getMessage());
            }
        } else if (manifest.path("manifestVersion").asInt(0) != 2) {
            issues.add("旧版安装包包含可执行入口，已禁止运行。安装记录和业务数据仍保留。");
        } else {
            policy.validateManifest(manifest);
            String workerIssue = workerLauncher.getWorkerIssue();
            if (workerIssue != null) {
                issues.add(workerIssue);
            }
            if (manifest.has("database")) {
                try {
                    gateway.verifyTables(plugin.getSha256(), manifest);
                } catch (AccessDeniedException | ServiceException exception) {
                    // 数据库是可选能力时，不影响用户使用已获准的其他功能。
                    databaseIssue = exception.getMessage();
                }
            }
        }
        return new InstalledPluginDetailVO(getInstallationInfo(plugin, catalog.getOfficialDigests()), manifest,
                plugin.getRuntimeGrants() == null ? jsonMapper.createArrayNode() : jsonMapper.readTree(plugin.getRuntimeGrants()),
                issues, databaseIssue, previousDigest, javaPackage && current != null ? current.getVersion() : null,
                retainedVersion,
                javaPackage ? javaRunner.getProcessId(plugin.getPluginId(), plugin.getSha256()) : null,
                plugin.getRuntimeError(), javaPackage && current != null ? jsonMapper.readTree(current.getRuntimeGrants()) : null);
    }

    /**
     * 使用同一份服务端清单判断安装来源，本地上传的官方原包也可以通过核验。
     *
     * @param plugin 安装记录
     * @param digests 版本摘要索引
     * @return 含官方核验结果的安装信息
     */
    private InstalledPluginVO getInstallationInfo(InstalledPlugin plugin, Map<String, String> digests) {
        InstalledPluginVO info = BeanConvertUtils.convert(plugin, InstalledPluginVO.class);
        info.setOfficial(plugin.matchesOfficialPackage(digests));
        info.setCanDeleteData(plugin.ownsBusinessTables());
        return info;
    }

    /**
     * 验证本地归档，保存尚未启用、未授权的安装记录。
     *
     * @param file 管理员上传的 ZIP 文件
     * @return 新建或已存在的相同安装记录主键
     */
    @Override
    public Long installPlugin(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() > PluginPackageReader.MAX_PACKAGE_SIZE) {
            throw new IllegalArgumentException("请上传不超过 64 MiB 的非空插件 ZIP 包");
        }
        Path path = null;
        try {
            path = Files.createTempFile("whim-plugin-", ".zip");
            file.transferTo(path);
            Path archive = path;
            String digest;
            try (InputStream input = Files.newInputStream(archive)) {
                digest = DigestUtils.sha256Hex(input);
            }
            InstalledPlugin plugin = new InstalledPlugin();
            JsonNode manifest;
            // 旧协议只允许根清单一个条目。两种格式分别严格验包，不能在新包校验失败后降级解释。
            boolean legacy;
            try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
                java.util.zip.ZipEntry first = zip.getNextEntry();
                legacy = first != null && "whim-plugin.json".equals(first.getName())
                        && zip.readNBytes(262145).length <= 262144 && zip.getNextEntry() == null;
            }
            if (legacy) {
                manifest = PluginPackageReader.readManifest(archive);
                policy.validateManifest(manifest);
            } else {
                manifest = releases.getManifest(JavaPluginPackage.read(archive, digest));
            }
            plugin.setPackageKind(legacy ? "legacy" : "java");
            plugin.setPluginId(manifest.get("pluginId").asString());
            plugin.setVersion(manifest.get("version").asString());
            plugin.setName(manifest.get("name").asString());
            plugin.setPackageSize(Files.size(archive));
            plugin.setSha256(digest);
            plugin.setManifest(manifest.toString());
            plugin.setEnabled(false);
            plugin.setGrantedCapabilityCount(0);
            // 唯一键裁决并发安装；冲突事务退出后再读已提交的获胜记录。
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);
            transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            try {
                transaction.executeWithoutResult(status -> {
                    if (!save(plugin)) {
                        throw new ServiceException("保存插件安装记录失败");
                    }
                    partService.addPackageParts(plugin.getId(), archive);
                });
                return plugin.getId();
            } catch (DuplicateKeyException exception) {
                InstalledPlugin existing = transaction.execute(status -> lambdaQuery()
                        .select(InstalledPlugin::getId, InstalledPlugin::getSha256)
                        .eq(InstalledPlugin::getPluginId, plugin.getPluginId())
                        .eq(InstalledPlugin::getVersion, plugin.getVersion()).one());
                if (existing == null) {
                    throw exception;
                }
                if (!digest.equals(existing.getSha256())) {
                    throw new IllegalArgumentException("此插件版本已安装，但上传内容不同，请发布新版本");
                }
                return existing.getId();
            }
        } catch (java.util.zip.ZipException | tools.jackson.core.JacksonException exception) {
            throw new IllegalArgumentException("插件 ZIP 或元数据格式无效", exception);
        } catch (IOException exception) {
            throw new ServiceException("读取或暂存插件包失败", exception);
        } finally {
            if (path != null) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException exception) {
                    log.warn("清理插件安装临时文件失败，路径={}", path, exception);
                }
            }
        }
    }
}
