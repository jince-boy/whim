package com.whim.plugin.model.vo;

import lombok.Value;
import tools.jackson.databind.JsonNode;

import java.time.LocalDateTime;
import java.util.List;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 插件版本、切换前差异与部署历史。
 */
@Value
public class PluginHistoryVO {
    List<Version> versions;
    List<Operation> operations;

    /**
     * @author Jince
     * @date 2026/12/26
     * @description 现存版本和数据兼容性检查。
     */
    @Value
    public static class Version {
        Long id;
        String version;
        String sha256;
        boolean enabled;
        JsonNode capabilities;
        JsonNode migrations;
        String blockedReason;
    }

    /**
     * @author Jince
     * @date 2026/12/26
     * @description 已脱敏的管理操作摘要。
     */
    @Value
    public static class Operation {
        String action;
        String version;
        String sha256;
        String previousDigest;
        String stage;
        String failureReason;
        Long operatorId;
        LocalDateTime time;
    }
}
