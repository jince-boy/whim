package com.whim.plugins.apppackage.model.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.Version;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 软件应用的公共目录，标识永久保留。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SoftwareApp extends BaseEntity {
    @Serial
    private static final long serialVersionUID = 1L;
    private Long id;
    private String appCode;
    private String name;
    @Version
    private Integer revision;
    @TableLogic
    private Long deleted;
}
