package com.whim.plugin.model.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/23
 * @description 插件风险确认，创建人为明确同意该安装包的管理员。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PluginRiskConsent extends BaseEntity {
    private Long id;
    private Long installationId;
    private String sha256;
    @TableLogic
    private Long deleted;
}
