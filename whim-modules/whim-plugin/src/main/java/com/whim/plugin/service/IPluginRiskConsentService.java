package com.whim.plugin.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.entity.PluginRiskConsent;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 管理当前管理员对第三方安装包的风险确认。
 */
public interface IPluginRiskConsentService extends IService<PluginRiskConsent> {

    /**
     * 判断当前管理员是否已确认该次安装的同一份归档。
     *
     * @param plugin 当前安装记录
     * @return 是否已有明确的风险确认
     */
    boolean hasAcceptedRisk(InstalledPlugin plugin);

    /**
     * 在持有安装行写锁的配置事务内校验并保存风险确认。
     *
     * @param plugin 已锁定的安装记录
     * @param acceptedDigest 操作者本次明确同意的安装包摘要
     */
    void confirmPluginRisk(InstalledPlugin plugin, String acceptedDigest);
}
