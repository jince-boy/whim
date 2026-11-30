package com.whim.plugin.model.entity;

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
    private String version;
    private String name;
    private String sha256;
    private Long packageSize;
    private String manifest;
    private Boolean enabled;
    private Integer grantedCapabilityCount;
    private String activePluginId;
    private String runtimeGrants;
    private String runtimeProgram;
    private String runtimePage;
    @TableLogic
    private Long deleted;
}
