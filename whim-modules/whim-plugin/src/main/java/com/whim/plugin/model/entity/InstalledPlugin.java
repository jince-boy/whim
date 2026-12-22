package com.whim.plugin.model.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Map;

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
    private String runtimePage;
    private String packageKind;
    private String runtimeError;
    private String dataOwner;
    private String databaseIdentity;
    private String tablePrefix;
    private Long attachmentOwnerId;
    @TableLogic
    private Long deleted;

    /**
     * 用安装时计算的完整归档摘要匹配宿主读取的官方版本，防止同名同版本冒充。
     *
     * @param digests 宿主官方仓库当前的版本摘要索引
     * @return 当前安装内容是否与官方发布一致
     */
    public boolean matchesOfficialPackage(Map<String, String> digests) {
        return sha256 != null && sha256.equalsIgnoreCase(digests.get(pluginId + "@" + version));
    }
}
