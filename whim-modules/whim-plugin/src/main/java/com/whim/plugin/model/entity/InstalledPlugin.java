package com.whim.plugin.model.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 本地安装的插件版本及其已校验的清单。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class InstalledPlugin extends BaseEntity {
    private Long id;
    private String pluginId;
    private String installSource;
    private String version;
    private String name;
    private String icon;
    /** 仅查询展示信息时读取，避免插件运行时反复加载图片。 */
    @TableField(select = false)
    private byte[] logoPng;
    private String sha256;
    private Long packageSize;
    private String manifest;
    private String settingsJson;
    private Boolean enabled;
    private Integer grantedCapabilityCount;
    private String activePluginId;
    private String runtimeGrants;
    private String savedGrants;
    private String runtimePage;
    private String packageKind;
    private String runtimeError;
    private String dataOwner;
    private String dataState;
    private String databaseIdentity;
    private String tablePrefix;
    private Long attachmentOwnerId;
    @TableLogic
    private Long deleted;

    /**
     * 仅允许当前打包格式的版本进入授权和启动流程。
     *
     * @return 是否可由当前宿主加载
     */
    public boolean isSupportedPackage() {
        return "java".equals(packageKind);
    }

    /**
     * 判断当前版本是否拥有由宿主直接管理的同库插件业务表。
     *
     * @return 是否可在卸载时选择数据处理方式
     */
    public boolean ownsBusinessTables() {
        return isSupportedPackage() && pluginId.equals(dataOwner)
                && tablePrefix != null && databaseIdentity != null;
    }

    /**
     * 只信任安装事务保存的来源，仓库下架及离线状态均不改变身份。
     *
     * @return 是否由官方市场安装
     */
    public boolean isOfficial() {
        return "market".equals(installSource);
    }
}
