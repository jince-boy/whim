package com.whim.plugin.model.vo;

import lombok.Data;
import lombok.Value;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 插件最近一小时的请求统计和有限诊断记录。
 */
@Data
public class PluginMonitorVO {
    private Long id;
    private String pluginId;
    private String name;
    private String version;
    private boolean enabled;
    private String runtimeError;
    private int concurrent;
    private int limit;
    private int consecutiveFailures;
    private long blockedUntil;
    private boolean probing;
    private long requests;
    private long failures;
    private long rejected;
    private long slow;
    private double average;
    private long p95;
    private long p99;
    private List<Minute> trend;
    private List<Incident> incidents;

    /**
     * @author Jince
     * @date 2026/12/26
     * @description 分钟时间点及请求量。
     */
    @Value
    public static class Minute {
        long time;
        long requests;
        long failures;
        long slow;
        long rejected;
    }

    /**
     * @author Jince
     * @date 2026/12/26
     * @description 只保留操作名、耗时和异常分类，不采集请求正文和异常详情。
     */
    @Value
    public static class Incident {
        long time;
        String operation;
        long elapsed;
        String reason;
    }
}
