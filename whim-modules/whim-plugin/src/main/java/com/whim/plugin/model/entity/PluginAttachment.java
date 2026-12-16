package com.whim.plugin.model.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 记录宿主分配的文件标识、所属安装版本和实际存储配置。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PluginAttachment extends BaseEntity {
    private Long id;
    private Long installationId;
    private String fileKey;
    private String fileName;
    private String platform;
    private String configName;
    private Long fileSize;
    private Boolean businessFile;
    @TableLogic
    private Long deleted;
}
