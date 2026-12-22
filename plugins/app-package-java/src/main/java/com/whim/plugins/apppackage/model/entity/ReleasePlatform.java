package com.whim.plugins.apppackage.model.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 平台历史发布上限。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ReleasePlatform extends BaseEntity {
    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String platform;
    private Integer publishedLimit;
    @TableLogic
    private Long deleted;
}
