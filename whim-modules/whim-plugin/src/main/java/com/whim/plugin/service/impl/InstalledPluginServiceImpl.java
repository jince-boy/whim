package com.whim.plugin.service.impl;

import com.baomidou.lock.annotation.Lock4j;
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
import com.whim.plugin.model.dto.LocalInstallDTO;
import com.whim.plugin.model.dto.MarketInstallDTO;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.vo.InstalledPluginDetailVO;
import com.whim.plugin.model.vo.InstalledPluginVO;
import com.whim.plugin.runtime.JavaPluginPackage;
import com.whim.plugin.runtime.JavaPluginRunner;
import com.whim.plugin.runtime.PluginReleasePolicy;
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
import java.util.Base64;
import java.util.List;
import java.util.zip.ZipEntry;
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
    private final PluginReleasePolicy releases;
    private final JavaPluginRunner javaRunner;
    private final PluginCatalogService catalog;
    private final PluginRiskConsentService riskConsents;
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
                        InstalledPlugin::getName, InstalledPlugin::getIcon, InstalledPlugin::getLogoPng, InstalledPlugin::getSha256,
                        InstalledPlugin::getPackageSize, InstalledPlugin::getSavedGrants, InstalledPlugin::getInstallSource,
                        InstalledPlugin::getEnabled, InstalledPlugin::getGrantedCapabilityCount, InstalledPlugin::getCreateTime,
                        InstalledPlugin::getPackageKind, InstalledPlugin::getDataOwner, InstalledPlugin::getTablePrefix,
                        InstalledPlugin::getDatabaseIdentity)
                .orderByDesc(InstalledPlugin::getCreateTime, InstalledPlugin::getId);
        return new PageDataVO<>(page(query.<InstalledPlugin>getPage(), conditions)
                .convert(this::getInstallationInfo));
    }

    /**
     * 读取安装元数据和该版本声明的操作、能力申请。
     *
     * @param id 安装记录主键
     * @return 安装详情
     */
    @Override
    public InstalledPluginDetailVO getInstalledPluginById(Long id) {
        // 详情需要包含默认查询排除的图片列，运行时查询不加载该列。
        InstalledPlugin plugin = lambdaQuery().select(InstalledPlugin.class, field -> true)
                .eq(InstalledPlugin::getId, id).one();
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
                // 停用不会释放表的归属。换包接管停用版本的数据也需要管理员确认原摘要。
                InstalledPlugin owner = lambdaQuery()
                        .select(InstalledPlugin::getVersion, InstalledPlugin::getSha256)
                        .eq(InstalledPlugin::getDataOwner, plugin.getPluginId())
                        .ne(InstalledPlugin::getId, plugin.getId()).one();
                if (owner == null && !plugin.getPluginId().equals(plugin.getDataOwner())) {
                    owner = baseMapper.getUninstalledDataOwner(plugin.getPluginId(), false);
                }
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
                issues.add("此版本使用旧页面入口，请安装 Vue 页面版本后切换，原业务数据会在升级时迁移");
            }
        } else if (manifest.path("manifestVersion").asInt(0) != 2) {
            issues.add("旧版安装包包含可执行入口，已禁止运行。安装记录和业务数据仍保留。");
        } else {
            policy.validateManifest(manifest);
            if (manifest.has("database")) {
                try {
                    gateway.verifyTables(plugin.getSha256(), manifest);
                } catch (AccessDeniedException | ServiceException exception) {
                    // 数据库是可选能力时，不影响用户使用已获准的其他功能。
                    databaseIssue = exception.getMessage();
                }
            }
        }
        // 停用时返回下次启用的选择，不把这些选择当作当前生效的运行授权。
        String grants = plugin.getEnabled() ? plugin.getRuntimeGrants() : plugin.getSavedGrants();
        // 只有成功发布才会登记附件归属或业务表归属。它们不能证明可选权限或个人风险确认。
        boolean canRestoreGrants = javaPackage && !plugin.getEnabled() && grants == null
                && (plugin.getAttachmentOwnerId() != null || plugin.ownsBusinessTables());
        return new InstalledPluginDetailVO(getInstallationInfo(plugin), manifest,
                grants == null ? jsonMapper.createArrayNode() : jsonMapper.readTree(grants),
                canRestoreGrants, riskConsents.hasAcceptedRisk(plugin),
                issues, databaseIssue, previousDigest, javaPackage && current != null ? current.getVersion() : null,
                retainedVersion,
                javaPackage ? javaRunner.getProcessId(plugin.getPluginId(), plugin.getSha256()) : null,
                plugin.getRuntimeError(), javaPackage && current != null ? jsonMapper.readTree(current.getRuntimeGrants()) : null);
    }

    /**
     * 按持久化安装来源生成展示信息，离线时仍能区分官方与第三方。
     *
     * @param plugin 安装记录
     * @return 含持久化安装来源的安装信息
     */
    private InstalledPluginVO getInstallationInfo(InstalledPlugin plugin) {
        InstalledPluginVO info = BeanConvertUtils.convert(plugin, InstalledPluginVO.class);
        if (!plugin.getEnabled() && plugin.getSavedGrants() != null) {
            info.setSavedCapabilityCount(jsonMapper.readTree(plugin.getSavedGrants()).size());
        }
        info.setOfficial(plugin.isOfficial());
        if (plugin.getLogoPng() != null) {
            info.setLogo("data:image/png;base64," + Base64.getEncoder().encodeToString(plugin.getLogoPng()));
        } else if (info.isOfficial()) {
            info.setLogo(catalog.getOfficialLogo(plugin.getSha256()));
        }
        info.setCanDeleteData(plugin.ownsBusinessTables());
        return info;
    }

    /**
     * 验证本地归档，保存尚未启用、未授权的安装记录。
     *
     * @param request 本地插件包及风险确认
     * @return 新建或已存在的相同安装记录主键
     */
    @Override
    @Lock4j(name = "plugin:install", expire = 120000)
    public Long installPlugin(LocalInstallDTO request) {
        if (!request.isAcceptRisk()) {
            throw new AccessDeniedException("请先确认本地插件的运行风险");
        }
        MultipartFile file = request.getFile();
        if (file == null || file.isEmpty() || file.getSize() > PluginPackageReader.MAX_PACKAGE_SIZE) {
            throw new IllegalArgumentException("请上传不超过 64 MiB 的非空插件 ZIP 包");
        }
        return savePackage(file, null);
    }

    /**
     * 通过服务端固定仓库获取并核验官方安装包。
     *
     * @param request 用户选择的插件版本和摘要
     * @return 安装记录主键
     */
    @Override
    @Lock4j(name = "plugin:install", expire = 120000)
    public Long installMarketPlugin(MarketInstallDTO request) {
        return savePackage(null, request);
    }

    /**
     * 两种渠道共用验包和入库事务。安装时只读取数据，不执行插件代码。
     *
     * @param file 本地文件，市场安装时为空
     * @param market 官方版本，手动上传时为空
     * @return 安装记录主键
     */
    private Long savePackage(MultipartFile file, MarketInstallDTO market) {
        Path path = null;
        try {
            path = Files.createTempFile("whim-plugin-", ".zip");
            if (market == null) {
                file.transferTo(path);
            } else {
                catalog.downloadMarketPackage(market, path);
            }
            Path archive = path;
            String digest;
            try (InputStream input = Files.newInputStream(archive)) {
                digest = DigestUtils.sha256Hex(input);
            }
            if (market != null && !digest.equalsIgnoreCase(market.getSha256())) {
                throw new ServiceException("官方包与市场清单摘要不一致，已拒绝安装");
            }
            InstalledPlugin plugin = new InstalledPlugin();
            plugin.setInstallSource(market == null ? "local" : "market");
            JsonNode manifest;
            // 仅根清单及可选图片属于声明式包，出现其他文件时必须通过完整的 Java 验包。
            boolean legacy = true;
            try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
                ZipEntry entry;
                int count = 0;
                while ((entry = zip.getNextEntry()) != null) {
                    int limit = switch (entry.getName()) {
                        case "whim-plugin.json" -> PluginPackageReader.MAX_MANIFEST_SIZE;
                        case PluginPackageReader.LOGO_FILE -> PluginPackageReader.MAX_LOGO_BYTES;
                        default -> 0;
                    };
                    if (++count > 2 || limit == 0 || zip.readNBytes(limit + 1).length > limit) {
                        legacy = false;
                        break;
                    }
                }
            }
            byte[] logo;
            if (legacy) {
                PluginPackageReader.LegacyPackage legacyPackage = PluginPackageReader.readLegacyPackage(archive);
                manifest = legacyPackage.getManifest();
                logo = legacyPackage.getLogo();
                policy.validateManifest(manifest);
                plugin.setIcon(PluginPackageReader.getPluginIcon(manifest));
            } else {
                JavaPluginPackage javaPackage = JavaPluginPackage.read(archive, digest);
                logo = javaPackage.getLogo();
                // 展示属性单独保存，保持旧版 Java 运行清单的归档一致性校验不变。
                plugin.setIcon(PluginPackageReader.getPluginIcon(javaPackage.getManifest()));
                manifest = releases.getManifest(javaPackage);
            }
            plugin.setLogoPng(PluginPackageReader.getLogoThumbnail(logo));
            plugin.setPackageKind(legacy ? "legacy" : "java");
            plugin.setPluginId(manifest.get("pluginId").asString());
            plugin.setVersion(manifest.get("version").asString());
            if (market != null) {
                if (!market.getPluginId().equals(plugin.getPluginId()) || !market.getVersion().equals(plugin.getVersion())) {
                    throw new ServiceException("官方安装包标识或版本与市场清单不一致");
                }
            } else if (catalog.isReserved(plugin.getPluginId())) {
                throw new IllegalArgumentException("此标识由官方市场保留，请通过插件市场安装或更新");
            }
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
                    // 两个入口共享安装锁，不能用另一渠道的新版本继承原版本的权限、业务表或附件。
                    if (baseMapper.hasSourceConflict(plugin.getPluginId(), plugin.getInstallSource())) {
                        throw new IllegalArgumentException("插件来源与已有版本或保留数据不一致，禁止跨渠道覆盖");
                    }
                    if (!save(plugin)) {
                        throw new ServiceException("保存插件安装记录失败");
                    }
                    partService.addPackageParts(plugin.getId(), archive);
                    if (market == null) {
                        riskConsents.confirmPluginRisk(plugin, digest);
                    }
                });
                return plugin.getId();
            } catch (DuplicateKeyException exception) {
                InstalledPlugin existing = transaction.execute(status -> lambdaQuery()
                        .select(InstalledPlugin::getId, InstalledPlugin::getSha256, InstalledPlugin::getInstallSource)
                        .eq(InstalledPlugin::getPluginId, plugin.getPluginId())
                        .eq(InstalledPlugin::getVersion, plugin.getVersion()).one());
                if (existing == null) {
                    throw exception;
                }
                if (!digest.equals(existing.getSha256()) || plugin.isOfficial() != existing.isOfficial()) {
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
