package com.whim.plugin.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.entity.PluginDeployment;
import com.whim.plugin.model.entity.PluginDeployment.Stage;
import com.whim.plugin.model.vo.PluginHistoryVO;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 管理插件部署阶段及管理员操作记录。
 */
public interface IPluginDeploymentService extends IService<PluginDeployment> {

    /**
     * 查询同一插件各版本最近一百次部署和管理操作。
     *
     * @param pluginId 插件标识
     * @return 按时间倒序排列的操作记录
     */
    List<PluginHistoryVO.Operation> getPluginOperations(String pluginId);

    /**
     * 查询重启后需在插件锁内复核的未完成部署。
     *
     * @return 待复核的部署主键和插件标识
     */
    List<PluginDeployment> getPendingDeployments();

    /**
     * 记录本次归档及预期接管的旧版本，避免业务事务回滚丢失部署线索。
     *
     * @param plugin 当前候选安装记录
     * @param previousDigest 被替换的版本摘要
     * @return 新建的部署记录
     */
    PluginDeployment addDeployment(InstalledPlugin plugin, String previousDigest);

    /**
     * 在管理事务内保存无需多阶段交接的操作，随业务变更一同提交。
     *
     * @param plugin 当时的安装信息
     * @param action 操作名称
     */
    void addOperation(InstalledPlugin plugin, String action);

    /**
     * 单独提交实际执行到的阶段，仅保存受控失败提示。
     *
     * @param deployment 当前部署
     * @param stage 新的部署阶段
     * @param reason 失败原因，正常推进时为空
     */
    void updateStage(PluginDeployment deployment, Stage stage, String reason);

    /**
     * 随版本交接事务将已启动的部署标记为切换中，回滚时保留原阶段。
     *
     * @param deployment 正在切换的部署记录
     */
    void updateDeploymentForSwitch(PluginDeployment deployment);
}
