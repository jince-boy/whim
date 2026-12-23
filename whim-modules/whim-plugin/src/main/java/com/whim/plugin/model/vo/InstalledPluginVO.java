package com.whim.plugin.model.vo;

import com.whim.plugin.model.entity.InstalledPlugin;
import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 已安装插件版本的列表信息。
 */
@Data
@AutoMapper(target = InstalledPlugin.class, convertGenerate = false)
public class InstalledPluginVO {
    private Long id;
    private String pluginId;
    private String version;
    private String name;
    private String icon;
    /** 插件包内图片生成的 PNG 缩略图，旧版官方包可使用同一归档的市场图片。 */
    private String logo;
    private String sha256;
    /** 官方仓库已核对标识、版本和完整归档摘要。 */
    private boolean official;
    private Long packageSize;
    private Boolean enabled;
    /** 当前版本拥有宿主管理的业务表，允许在卸载时选择保留或删除。 */
    private boolean canDeleteData;
    private Integer grantedCapabilityCount;
    /** 停用期间保留的选择数量，尚未配置时为空。 */
    private Integer savedCapabilityCount;
    private LocalDateTime createTime;
}
