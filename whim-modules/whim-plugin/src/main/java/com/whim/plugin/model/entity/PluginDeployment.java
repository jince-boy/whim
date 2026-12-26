package com.whim.plugin.model.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 一次 Java 插件部署的持久化进度，独立于安装记录和 Flyway 迁移历史。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PluginDeployment extends BaseEntity {
    private Long id;
    private String pluginId;
    private Long installationId;
    private String sha256;
    private String previousDigest;
    private String operationType;
    private String targetVersion;
    private Stage stage;
    private String failureReason;
    @TableLogic
    private Long deleted;

    /**
     * @author Jince
     * @date 2026/12/26
     * @description 部署阶段，只有 SWITCHING 及 SUCCESS 能证明版本交接事务已经提交。
     */
    public enum Stage {
        PREPARING, MIGRATING, STARTING, SWITCHING, SUCCESS, FAILED
    }
}
