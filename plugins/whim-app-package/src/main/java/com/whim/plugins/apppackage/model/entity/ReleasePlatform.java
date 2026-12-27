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
    private String appCode;
    private String clientPlatform;
    private String channel;
    private Integer publishedLimit;
    @TableLogic
    private Long deleted;

    /**
     * 解析对外平台名，兼容早期直接用平台名作为主发布线路标识的记录。
     *
     * @return 客户端平台
     */
    public String getClientPlatform() {
        return clientPlatform == null ? platform : clientPlatform;
    }
}
