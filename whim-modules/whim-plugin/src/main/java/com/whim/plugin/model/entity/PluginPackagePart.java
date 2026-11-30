package com.whim.plugin.model.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 原始插件包的有序二进制分块。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PluginPackagePart extends BaseEntity {
    private Long id;
    private Long installationId;
    private Integer partNumber;
    private byte[] content;
    @TableLogic
    private Long deleted;
}
