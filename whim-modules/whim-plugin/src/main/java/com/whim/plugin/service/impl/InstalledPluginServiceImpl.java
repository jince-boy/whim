package com.whim.plugin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.core.utils.BeanConvertUtils;
import com.whim.mybatisplus.model.dto.PageQueryDTO;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.plugin.mapper.InstalledPluginMapper;
import com.whim.plugin.model.dto.LocalInstallDTO;
import com.whim.plugin.model.dto.MarketInstallDTO;
import com.whim.plugin.model.dto.PluginSettingsDTO;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.vo.InstalledPluginDetailVO;
import com.whim.plugin.model.vo.InstalledPluginVO;
import com.whim.plugin.model.vo.PluginHistoryVO;
import com.whim.plugin.model.vo.PluginMarketVO;
import com.whim.plugin.model.vo.PluginMonitorVO;
import com.whim.plugin.model.vo.PluginPreviewVO;
import com.whim.plugin.runtime.archive.JavaPluginPackage;
import com.whim.plugin.runtime.archive.PluginExtensions;
import com.whim.plugin.runtime.archive.PluginReleasePolicy;
import com.whim.plugin.runtime.execution.PluginExecution;
import com.whim.plugin.service.IInstalledPluginService;
import com.whim.plugin.service.IPluginDeploymentService;
import com.whim.plugin.service.IPluginPackagePartService;
import com.whim.plugin.service.IPluginRiskConsentService;
import com.whim.plugin.support.PluginCatalogClient;
import com.whim.plugin.support.PluginLifecycleLock;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 校验并保存插件安装包，维护各版本的运行配置、监控和历史。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InstalledPluginServiceImpl extends ServiceImpl<InstalledPluginMapper, InstalledPlugin>
        implements IInstalledPluginService {
    private final IPluginPackagePartService partService;
    private final IPluginDeploymentService deployments;
    private final PluginReleasePolicy releases;
    private final PluginLifecycleLock lifecycleLock;
    private final PluginCatalogClient catalog;
    private final IPluginRiskConsentService riskConsents;
    private final PlatformTransactionManager transactionManager;
    private final PluginExecution execution;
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
        JsonNode manifest = jsonMapper.readTree(plugin.getManifest());
        List<String> issues = new ArrayList<>();
        InstalledPlugin current = plugin.getEnabled() ? plugin : lambdaQuery()
                .select(InstalledPlugin::getVersion, InstalledPlugin::getSha256, InstalledPlugin::getRuntimeGrants)
                .eq(InstalledPlugin::getActivePluginId, plugin.getPluginId()).eq(InstalledPlugin::getEnabled, true).one();
        String previousDigest = current != null && !plugin.getEnabled() ? current.getSha256() : null;
        String retainedVersion = null;
        if (!plugin.isSupportedPackage()) {
            issues.add("请用当前工程重新构建并安装插件");
        } else if (current == null) {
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
        // 停用版本只返回下次启用的选择，不作为当前授权。
        String grants = plugin.getEnabled() ? plugin.getRuntimeGrants() : plugin.getSavedGrants();
        return new InstalledPluginDetailVO(getInstallationInfo(plugin), manifest,
                grants == null ? jsonMapper.createArrayNode() : jsonMapper.readTree(grants),
                riskConsents.hasAcceptedRisk(plugin), issues, previousDigest,
                current == null ? null : current.getVersion(), retainedVersion, plugin.getRuntimeError(),
                current == null ? null : jsonMapper.readTree(current.getRuntimeGrants()));
    }

    /**
     * 读取上传包的展示信息、授权、迁移和当前运行版本，不加载插件代码。
     *
     * @param file 上传的本地归档
     * @return 经校验的预览
     */
    @Override
    public PluginPreviewVO getPluginPreview(MultipartFile file) {
        return inspectPackage(file, null, inspection -> {
            InstalledPlugin plugin = inspection.plugin;
            validateInstallSource(plugin.getPluginId(), plugin.getInstallSource());
            InstalledPlugin current = lambdaQuery().select(InstalledPlugin::getManifest)
                    .eq(InstalledPlugin::getActivePluginId, plugin.getPluginId()).one();
            JsonNode source = inspection.candidate.getManifest();
            Map<String, String> scripts = new LinkedHashMap<>();
            inspection.candidate.getResources().forEach((name, bytes) -> {
                if (name.startsWith("database/migration/")) {
                    scripts.put(name.substring(name.lastIndexOf('/') + 1), new String(bytes, StandardCharsets.UTF_8));
                }
            });
            return new PluginPreviewVO(jsonMapper.readTree(plugin.getManifest()), plugin.getSha256(),
                    source.path("author").asString(""), source.path("description").asString(""),
                    source.get("compatibility"), scripts,
                    current == null ? null : jsonMapper.readTree(current.getManifest()));
        });
    }

    /**
     * 刷新市场清单，只有内容相同的安装包才标记为已安装。
     *
     * @return 市场来源、清单发布状态及版本列表
     */
    @Override
    public PluginMarketVO getPluginMarket() {
        PluginMarketVO market = catalog.refreshCatalog();
        if (market.getPlugins().isEmpty()) {
            return market;
        }
        Map<String, PluginMarketVO.Item> versions = market.getPlugins().stream().collect(Collectors.toMap(
                item -> item.getPluginId() + "@" + item.getVersion(), Function.identity()));
        List<String> pluginIds = market.getPlugins().stream().map(PluginMarketVO.Item::getPluginId).distinct().toList();
        List<InstalledPlugin> local = lambdaQuery()
                .select(InstalledPlugin::getPluginId, InstalledPlugin::getVersion, InstalledPlugin::getSha256)
                .eq(InstalledPlugin::getInstallSource, "market").in(InstalledPlugin::getPluginId, pluginIds).list();
        for (InstalledPlugin installation : local) {
            PluginMarketVO.Item item = versions.get(installation.getPluginId() + "@" + installation.getVersion());
            if (item != null && item.getSha256().equalsIgnoreCase(installation.getSha256())) {
                item.setInstalled(true);
            }
        }
        return market;
    }

    /**
     * 按安装记录查询当前版本的有效配置。
     *
     * @param id 安装记录主键
     * @return 已校验的配置
     */
    @Override
    public JsonNode getPluginSettings(Long id) {
        InstalledPlugin item = getById(id);
        if (item == null) {
            throw new IllegalArgumentException("插件版本不存在");
        }
        return PluginExtensions.getSettings(jsonMapper.readTree(item.getManifest()).path("settings"),
                item.getSettingsJson() == null ? null : jsonMapper.readTree(item.getSettingsJson()));
    }

    /**
     * 按插件标识展示运行版本，未启用时展示最后安装的版本。
     *
     * @return 本机插件监控列表
     */
    @Override
    public List<PluginMonitorVO> getPluginMonitor() {
        // 同一插件只展示一条记录，优先运行版本，其余按安装时间倒序取最新版本。
        Set<String> included = new HashSet<>();
        return lambdaQuery().select(InstalledPlugin::getId, InstalledPlugin::getPluginId,
                        InstalledPlugin::getVersion, InstalledPlugin::getName, InstalledPlugin::getEnabled,
                        InstalledPlugin::getRuntimeError)
                .orderByDesc(InstalledPlugin::getEnabled).orderByDesc(InstalledPlugin::getId).list().stream()
                .filter(item -> included.add(item.getPluginId())).map(item -> {
                    PluginMonitorVO view = new PluginMonitorVO();
                    view.setId(item.getId());
                    view.setPluginId(item.getPluginId());
                    view.setVersion(item.getVersion());
                    view.setName(item.getName());
                    view.setEnabled(item.getEnabled());
                    view.setRuntimeError(item.getRuntimeError());
                    execution.getMetrics(view);
                    return view;
                }).toList();
    }

    /**
     * 按归属版本检查历史迁移摘要，最终切换仍须在安装行锁内复核。
     *
     * @param pluginId 插件标识
     * @return 可选版本及最近一百次操作
     */
    @Override
    public PluginHistoryVO getPluginHistory(String pluginId) {
        List<InstalledPlugin> items = lambdaQuery()
                .select(InstalledPlugin::getId, InstalledPlugin::getVersion, InstalledPlugin::getSha256,
                        InstalledPlugin::getEnabled, InstalledPlugin::getDataOwner, InstalledPlugin::getPackageKind,
                        InstalledPlugin::getManifest)
                .eq(InstalledPlugin::getPluginId, pluginId).orderByDesc(InstalledPlugin::getId).list();
        JsonNode applied = items.stream().filter(item -> item.getDataOwner() != null)
                .map(item -> jsonMapper.readTree(item.getManifest()).path("migrations")).findFirst()
                .orElse(jsonMapper.createObjectNode());
        List<PluginHistoryVO.Version> versions = items.stream().map(item -> {
            JsonNode manifest = jsonMapper.readTree(item.getManifest());
            JsonNode scripts = manifest.path("migrations");
            // 版本列表与启用入口使用同一格式限制，避免对只读安装记录给出可切换的提示。
            String blockedReason = null;
            if (!item.isSupportedPackage()) {
                blockedReason = "请用当前工程重新构建并安装插件";
            } else if (applied.properties().stream().anyMatch(entry ->
                    !entry.getValue().equals(scripts.path(entry.getKey())))) {
                blockedReason = "此版本缺少已执行的迁移或摘要不同，禁止直接回退";
            }
            return new PluginHistoryVO.Version(item.getId(), item.getVersion(), item.getSha256(), item.getEnabled(),
                    manifest.get("capabilities"), scripts.isMissingNode() ? jsonMapper.createObjectNode() : scripts,
                    blockedReason);
        }).toList();
        return new PluginHistoryVO(versions, deployments.getPluginOperations(pluginId));
    }

    /**
     * 查询已卸载但仍需清理业务数据的插件。
     *
     * @return 待清理的插件标识
     */
    @Override
    public List<String> getPendingDeletionPluginIds() {
        return baseMapper.getPendingDeletionPluginIds();
    }

    /**
     * 验证本地归档，保存尚未启用、未授权的安装记录。
     *
     * @param request 本地插件包及风险确认
     * @return 新建或已存在的相同安装记录主键
     */
    @Override
    public Long installPlugin(LocalInstallDTO request) {
        if (!request.isAcceptRisk()) {
            throw new AccessDeniedException("请先确认本地插件的运行风险");
        }
        return inspectPackage(request.getFile(), null, inspection -> {
            if (!inspection.plugin.getSha256().equals(request.getSha256())) {
                throw new IllegalArgumentException("安装包与预览内容不一致，请重新确认");
            }
            return savePackage(inspection);
        });
    }

    /**
     * 通过服务端固定仓库获取并核验官方安装包。
     *
     * @param request 用户选择的插件版本和摘要
     * @return 安装记录主键
     */
    @Override
    public Long installMarketPlugin(MarketInstallDTO request) {
        // 在联网下载前提示本机已有的第三方插件，避免被网络或市场版本错误掩盖。
        validateInstallSource(request.getPluginId(), "market");
        return inspectPackage(null, request, this::savePackage);
    }

    /**
     * 按本机实际安装和数据归属检查标识冲突，同一来源允许安装新版本。
     *
     * @param pluginId 插件标识
     * @param source 本次安装来源
     */
    private void validateInstallSource(String pluginId, String source) {
        InstalledPlugin conflict = baseMapper.getSourceConflict(pluginId, source);
        if (conflict == null) {
            return;
        }
        String owner = conflict.isOfficial() ? "官方插件" : "第三方插件";
        String reason = switch (conflict.getDataState()) {
            case "retained" -> owner + "已卸载，但仍保留业务数据";
            case "purging" -> owner + "的业务数据正在清理，请稍后重试";
            case null, default -> "已安装同标识的" + owner + "（" + conflict.getVersion() + "）";
        };
        throw new IllegalArgumentException("插件标识「" + pluginId + "」冲突，无法跨来源安装。" + reason);
    }

    /**
     * 按当前清单校验完整配置，同事务记录管理员操作，不在操作记录写入配置正文。
     *
     * @param parameter 版本及配置值
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updatePluginSettings(PluginSettingsDTO parameter) {
        // 与版本切换和卸载共用安装行写锁，确保配置与操作记录对应同一个有效版本。
        InstalledPlugin item = lambdaQuery().eq(InstalledPlugin::getId, parameter.getId()).last("FOR UPDATE").one();
        if (item == null) {
            throw new IllegalArgumentException("插件版本不存在");
        }
        JsonNode settings = PluginExtensions.getSettings(jsonMapper.readTree(item.getManifest()).path("settings"),
                parameter.getValues());
        if (!lambdaUpdate().eq(InstalledPlugin::getId, item.getId())
                .set(InstalledPlugin::getSettingsJson, settings.toString()).update(new InstalledPlugin())) {
            throw new IllegalStateException("保存插件配置失败");
        }
        deployments.addOperation(item, "更新运行配置");
    }

    /**
     * 原事务释放行锁后单独保存管理错误，禁止将归档内容和堆栈返回前端。
     *
     * @param plugin 发生故障的安装版本
     * @param reason 受控提示
     */
    @Override
    public void updatePluginErrorAfterRollback(InstalledPlugin plugin, String reason) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 失败记录独立提交，避免随业务事务回滚丢失。
             *
             * @param status 原事务结果
             */
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    String message = reason == null ? "插件运行异常" : reason.substring(0, Math.min(300, reason.length()));
                    TransactionTemplate template = new TransactionTemplate(transactionManager);
                    template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                    template.executeWithoutResult(state -> lambdaUpdate().eq(InstalledPlugin::getId, plugin.getId())
                            .set(InstalledPlugin::getRuntimeError, message).update(new InstalledPlugin()));
                    log.warn("Java 插件操作失败，插件={}，摘要={}，原因={}", plugin.getPluginId(), plugin.getSha256(), message);
                }
            }
        });
    }

    /**
     * 只针对仍然启用的安装版本清除熔断。
     *
     * @param id 安装记录主键
     */
    @Override
    public void resetPluginCircuit(Long id) {
        InstalledPlugin item = getById(id);
        if (item == null || !item.getEnabled()) {
            throw new IllegalArgumentException("运行版本已变更，请刷新插件监控");
        }
        execution.resetCircuit(item.getPluginId());
        deployments.addOperation(item, "解除熔断");
    }

    /**
     * 在当前事务内锁定已卸载版本的数据归属，防止接回数据和清理数据并发进行。
     *
     * @param pluginId 插件标识
     * @return 仍保留数据归属的卸载记录，无匹配记录时为空
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public InstalledPlugin lockUninstalledDataOwner(String pluginId) {
        return baseMapper.getUninstalledDataOwner(pluginId, true);
    }

    /**
     * 接回或清理完成后，按加锁时的数据状态释放原版本的归属。
     *
     * @param owner 已锁定并核对归属的卸载记录
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void releaseUninstalledDataOwner(InstalledPlugin owner) {
        // 状态不符时回滚本次交接，禁止将其他清理任务的归属一并释放。
        if (baseMapper.clearUninstalledDataState(owner.getId(), owner.getDataState()) != 1) {
            throw new ServiceException("retained".equals(owner.getDataState()) ? "接回插件数据失败，请重新确认" : "清理插件数据归属失败");
        }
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
        }
        info.setCanDeleteData(plugin.ownsBusinessTables());
        return info;
    }

    /**
     * 仅在校验、摘要确认完成后入库，避免预览产生安装副作用。
     *
     * @param inspection 已验证安装包
     * @return 安装记录主键
     */
    private Long savePackage(Inspection inspection) {
        InstalledPlugin plugin = inspection.plugin;
        Path archive = inspection.archive;
        String digest = plugin.getSha256();
        // 下载和验包不占用锁，取得可信标识后才与同插件的启停和数据清理互斥。
        return lifecycleLock.execute(plugin.getPluginId(), () -> {
            // 唯一键裁决并发安装；冲突事务退出后再读已提交的获胜记录。
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);
            transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            try {
                transaction.executeWithoutResult(status -> {
                    // 在同一标识的安装锁内复查，避免预览或下载期间另一来源抢先安装。
                    validateInstallSource(plugin.getPluginId(), plugin.getInstallSource());
                    if (!save(plugin)) {
                        throw new ServiceException("保存插件安装记录失败");
                    }
                    partService.addPackageParts(plugin.getId(), archive);
                    deployments.addOperation(plugin, "安装");
                    if (!plugin.isOfficial()) {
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
        });
    }

    /**
     * 共用原始归档校验和清理，所有验证均在加载插件前完成。
     *
     * @param file 本地文件，市场安装时为空
     * @param market 官方版本，手动上传时为空
     * @param action 校验成功后的只读预览或安装
     * @param <T> 处理结果类型
     * @return 处理结果
     */
    private <T> T inspectPackage(MultipartFile file, MarketInstallDTO market, Function<Inspection, T> action) {
        if (market == null && (file == null || file.isEmpty() || file.getSize() > JavaPluginPackage.MAX_PACKAGE_SIZE)) {
            throw new IllegalArgumentException("请上传不超过 64 MiB 的非空插件 ZIP 包");
        }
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
            JavaPluginPackage candidate = JavaPluginPackage.read(archive, digest);
            JsonNode manifest = releases.getManifest(candidate);
            plugin.setIcon(JavaPluginPackage.getPluginIcon(candidate.getManifest()));
            plugin.setLogoPng(JavaPluginPackage.getLogoThumbnail(candidate.getLogo()));
            plugin.setPackageKind("java");
            plugin.setPluginId(manifest.get("pluginId").asString());
            plugin.setVersion(manifest.get("version").asString());
            if (market != null) {
                if (!market.getPluginId().equals(plugin.getPluginId()) || !market.getVersion().equals(plugin.getVersion())) {
                    throw new ServiceException("官方安装包标识或版本与市场清单不一致");
                }
            }
            plugin.setName(manifest.get("name").asString());
            plugin.setPackageSize(Files.size(archive));
            plugin.setSha256(digest);
            plugin.setManifest(manifest.toString());
            plugin.setEnabled(false);
            plugin.setGrantedCapabilityCount(0);
            return action.apply(new Inspection(plugin, archive, candidate));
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

    /**
     * @author Jince
     * @date 2026/12/26
     * @description 临时归档的验证结果，仅在临时文件释放前供安装或预览使用。
     */
    @Value
    private static class Inspection {
        InstalledPlugin plugin;
        Path archive;
        JavaPluginPackage candidate;
    }
}
