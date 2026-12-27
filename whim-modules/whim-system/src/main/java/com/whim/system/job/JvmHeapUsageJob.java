package com.whim.system.job;

import com.aizuda.snailjob.client.job.core.annotation.JobExecutor;
import com.aizuda.snailjob.client.job.core.dto.JobArgs;
import com.aizuda.snailjob.common.log.SnailJobLog;
import com.aizuda.snailjob.model.dto.ExecuteResult;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 按调度计划采集执行节点的 JVM 堆内存用量。
 */
@Component
@ConditionalOnBooleanProperty(prefix = "snail-job", name = "enabled")
@JobExecutor(name = "whimJvmHeapUsage")
public class JvmHeapUsageJob {

    /**
     * 向调度中心报告当前节点的堆内存快照。
     *
     * @param jobArgs 调度中心下发的任务参数
     * @return 当前已用堆内存字节数
     */
    public ExecuteResult jobExecute(JobArgs jobArgs) {
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        SnailJobLog.REMOTE.info("JVM 堆内存已用 {} 字节，已提交 {} 字节", heap.getUsed(), heap.getCommitted());
        return ExecuteResult.success(heap.getUsed());
    }
}
