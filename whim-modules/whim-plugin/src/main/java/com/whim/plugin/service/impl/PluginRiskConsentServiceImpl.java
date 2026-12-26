package com.whim.plugin.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.plugin.mapper.PluginRiskConsentMapper;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.entity.PluginRiskConsent;
import com.whim.plugin.service.IPluginRiskConsentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * @author Jince
 * @date 2026/12/23
 * @description 按管理员、安装记录和归档摘要管理第三方插件风险确认。
 */
@Service
@RequiredArgsConstructor
public class PluginRiskConsentServiceImpl extends ServiceImpl<PluginRiskConsentMapper, PluginRiskConsent>
        implements IPluginRiskConsentService {
    private final AuthenticationContext authentication;

    /**
     * 判断当前管理员是否已确认该次安装的同一份归档。
     *
     * @param plugin 当前安装记录
     * @return 是否已有明确的风险确认
     */
    @Override
    public boolean hasAcceptedRisk(InstalledPlugin plugin) {
        return lambdaQuery().eq(PluginRiskConsent::getInstallationId, plugin.getId())
                .eq(PluginRiskConsent::getCreateBy, authentication.getUserId())
                .eq(PluginRiskConsent::getSha256, plugin.getSha256()).exists();
    }

    /**
     * 在持有安装行写锁的配置事务内校验并保存风险确认。
     *
     * @param plugin 已锁定的安装记录
     * @param acceptedDigest 操作者本次明确同意的安装包摘要
     */
    @Override
    public void confirmPluginRisk(InstalledPlugin plugin, String acceptedDigest) {
        // 即使已有确认记录，也不能接受本次提交与实际安装包不符的摘要。
        if (acceptedDigest != null && !acceptedDigest.equals(plugin.getSha256())) {
            throw new AccessDeniedException("确认的安装包与当前版本不一致，请刷新详情后重新确认");
        }
        if (hasAcceptedRisk(plugin)) {
            return;
        }
        if (acceptedDigest == null) {
            throw new AccessDeniedException("请刷新详情并确认本地第三方插件运行风险");
        }
        PluginRiskConsent consent = new PluginRiskConsent();
        consent.setInstallationId(plugin.getId());
        consent.setSha256(plugin.getSha256());
        if (!save(consent)) {
            throw new ServiceException("保存插件风险确认失败");
        }
    }
}
