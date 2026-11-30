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
    private String sha256;
    private Long packageSize;
    private Boolean enabled;
    private Integer grantedCapabilityCount;
    private LocalDateTime createTime;
}
