package com.whim.plugin.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.whim.mybatisplus.model.dto.PageQueryDTO;
import com.whim.mybatisplus.model.vo.PageDataVO;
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
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;

import java.util.List;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 管理插件安装版本、运行配置、监控和操作历史。
 */
public interface IInstalledPluginService extends IService<InstalledPlugin> {

    /**
     * 按安装时间倒序查询已安装的插件版本。
     *
     * @param query 分页参数
     * @return 安装记录分页
     */
    PageDataVO<InstalledPluginVO> getInstalledPluginPage(PageQueryDTO query);

    /**
     * 查询指定安装记录及其能力申请。
     *
     * @param id 安装记录主键
     * @return 安装详情
     */
    InstalledPluginDetailVO getInstalledPluginById(Long id);

    /**
     * 只读预览上传的本地插件包。
     *
     * @param file 待检查的安装归档
     * @return 预览信息
     */
    PluginPreviewVO getPluginPreview(MultipartFile file);

    /**
     * 刷新市场清单，只有内容相同的安装包才标记为已安装。
     *
     * @return 市场来源、清单发布状态及版本列表
     */
    PluginMarketVO getPluginMarket();

    /**
     * 按安装记录查询当前版本的有效配置。
     *
     * @param id 安装记录主键
     * @return 已校验的配置
     */
    JsonNode getPluginSettings(Long id);

    /**
     * 按插件标识展示运行版本，未启用时展示最后安装的版本。
     *
     * @return 本机插件监控列表
     */
    List<PluginMonitorVO> getPluginMonitor();

    /**
     * 按归属版本检查历史迁移摘要，最终切换仍须在安装行锁内复核。
     *
     * @param pluginId 插件标识
     * @return 可选版本及最近一百次操作
     */
    PluginHistoryVO getPluginHistory(String pluginId);

    /**
     * 查询已卸载但仍需清理业务数据的插件。
     *
     * @return 待清理的插件标识
     */
    List<String> getPendingDeletionPluginIds();

    /**
     * 校验并保存本地插件包，重复上传相同版本和内容时返回已有记录。
     *
     * @param request 本地安装包和风险确认
     * @return 安装记录主键
     */
    Long installPlugin(LocalInstallDTO request);

    /**
     * 从官方清单核验并安装指定版本。
     *
     * @param request 官方插件标识、版本及预期摘要
     * @return 安装记录主键
     */
    Long installMarketPlugin(MarketInstallDTO request);

    /**
     * 按当前清单校验完整配置，同事务记录管理员操作，不在操作记录写入配置正文。
     *
     * @param parameter 版本及配置值
     */
    void updatePluginSettings(PluginSettingsDTO parameter);

    /**
     * 原事务释放行锁后单独保存管理错误，禁止将归档内容和堆栈返回前端。
     *
     * @param plugin 发生故障的安装版本
     * @param reason 受控提示
     */
    void updatePluginErrorAfterRollback(InstalledPlugin plugin, String reason);

    /**
     * 只针对仍然启用的安装版本清除熔断。
     *
     * @param id 安装记录主键
     */
    void resetPluginCircuit(Long id);

    /**
     * 在当前事务内锁定已卸载版本的数据归属，防止接回数据和清理数据并发进行。
     *
     * @param pluginId 插件标识
     * @return 仍保留数据归属的卸载记录，无匹配记录时为空
     */
    InstalledPlugin lockUninstalledDataOwner(String pluginId);

    /**
     * 接回或清理完成后，按加锁时的数据状态释放原版本的归属。
     *
     * @param owner 已锁定并核对归属的卸载记录
     */
    void releaseUninstalledDataOwner(InstalledPlugin owner);
}
