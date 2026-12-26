package com.whim.plugin.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.exception.ServiceException;
import com.whim.plugin.mapper.PluginDeploymentMapper;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.entity.PluginDeployment;
import com.whim.plugin.model.entity.PluginDeployment.Stage;
import com.whim.plugin.model.vo.PluginHistoryVO;
import com.whim.plugin.service.IPluginDeploymentService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 管理部署进度与操作历史，区分独立提交的阶段和随版本交接提交的状态。
 */
@Service
public class PluginDeploymentServiceImpl extends ServiceImpl<PluginDeploymentMapper, PluginDeployment>
        implements IPluginDeploymentService {

    /**
     * 查询同一插件各版本最近一百次部署和管理操作。
     *
     * @param pluginId 插件标识
     * @return 按时间倒序排列的操作记录
     */
    @Override
    public List<PluginHistoryVO.Operation> getPluginOperations(String pluginId) {
        return lambdaQuery().eq(PluginDeployment::getPluginId, pluginId)
                .orderByDesc(PluginDeployment::getId).page(new Page<>(1, 100, false)).getRecords().stream()
                .map(item -> new PluginHistoryVO.Operation(item.getOperationType(), item.getTargetVersion(),
                        item.getSha256(), item.getPreviousDigest(), item.getStage().name(), item.getFailureReason(),
                        item.getCreateBy(), item.getCreateTime())).toList();
    }

    /**
     * 查询重启后需在插件锁内复核的未完成部署。
     *
     * @return 待复核的部署主键和插件标识
     */
    @Override
    public List<PluginDeployment> getPendingDeployments() {
        // 取得插件锁后还要重新读取最新阶段，扫描时只取定位记录所需的字段。
        return lambdaQuery().select(PluginDeployment::getId, PluginDeployment::getPluginId)
                .in(PluginDeployment::getStage, Stage.PREPARING, Stage.MIGRATING, Stage.STARTING, Stage.SWITCHING)
                .list();
    }

    /**
     * 记录本次归档及预期接管的旧版本，避免业务事务回滚丢失部署线索。
     *
     * @param plugin 当前候选安装记录
     * @param previousDigest 被替换的版本摘要
     * @return 新建的部署记录
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public PluginDeployment addDeployment(InstalledPlugin plugin, String previousDigest) {
        PluginDeployment deployment = new PluginDeployment();
        deployment.setPluginId(plugin.getPluginId());
        deployment.setInstallationId(plugin.getId());
        deployment.setSha256(plugin.getSha256());
        deployment.setPreviousDigest(previousDigest);
        deployment.setOperationType(previousDigest == null ? "启用或更新授权" : "版本切换");
        deployment.setTargetVersion(plugin.getVersion());
        deployment.setStage(Stage.PREPARING);
        if (!save(deployment)) {
            throw new ServiceException("记录插件部署进度失败");
        }
        return deployment;
    }

    /**
     * 在管理事务内保存无需多阶段交接的操作，随业务变更一同提交。
     *
     * @param plugin 当时的安装信息
     * @param action 操作名称
     */
    @Override
    public void addOperation(InstalledPlugin plugin, String action) {
        PluginDeployment item = new PluginDeployment();
        item.setPluginId(plugin.getPluginId());
        item.setInstallationId(plugin.getId());
        item.setSha256(plugin.getSha256());
        item.setTargetVersion(plugin.getVersion());
        item.setOperationType(action);
        item.setStage(Stage.SUCCESS);
        if (!save(item)) {
            throw new ServiceException("记录插件管理操作失败");
        }
    }

    /**
     * 单独提交实际执行到的阶段，仅保存受控失败提示。
     *
     * @param deployment 当前部署
     * @param stage 新的部署阶段
     * @param reason 失败原因，正常推进时为空
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void updateStage(PluginDeployment deployment, Stage stage, String reason) {
        if (!lambdaUpdate().eq(PluginDeployment::getId, deployment.getId())
                .notIn(PluginDeployment::getStage, Stage.SUCCESS, Stage.FAILED)
                .set(PluginDeployment::getStage, stage)
                .set(PluginDeployment::getFailureReason, reason).update(new PluginDeployment())) {
            throw new ServiceException("插件部署进度已变化");
        }
        deployment.setStage(stage);
    }

    /**
     * 随版本交接事务将已启动的部署标记为切换中，回滚时保留原阶段。
     *
     * @param deployment 正在切换的部署记录
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void updateDeploymentForSwitch(PluginDeployment deployment) {
        // 只有版本、附件归属和菜单一起提交，恢复程序才会读到 SWITCHING。
        if (!lambdaUpdate().eq(PluginDeployment::getId, deployment.getId())
                .eq(PluginDeployment::getStage, Stage.STARTING)
                .set(PluginDeployment::getStage, Stage.SWITCHING).update(new PluginDeployment())) {
            throw new ServiceException("插件部署状态已变化，请重新检查版本");
        }
        deployment.setStage(Stage.SWITCHING);
    }
}
