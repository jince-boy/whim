package com.whim.plugin.worker;

import com.whim.plugin.sdk.PluginCallContext;
import com.whim.plugin.sdk.PluginCallException;
import com.whim.plugin.sdk.PluginCapability;
import com.whim.plugin.sdk.PluginErrorCode;
import com.whim.plugin.sdk.WhimOrganizationService;
import com.whim.plugin.sdk.model.vo.EmployeeSummaryVO;
import com.whim.plugin.sdk.model.vo.PluginDepartment;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 一次已授权的 Java 操作，绑定当前线程，避免跨请求共享身份和安装授权。
 */
@RequiredArgsConstructor
final class PluginInvocation implements PluginCallContext {
    private final ScopedValue<PluginInvocation> scope;
    private final Thread caller = Thread.currentThread();
    private final String pluginId;
    private final JsonNode request;
    private final HostChannel channel;

    /**
     * 获取当前安装的插件标识。
     *
     * @return 插件标识
     */
    @Override
    public String getPluginId() {
        requireActive();
        return pluginId;
    }

    /**
     * 获取本次操作码。
     *
     * @return 操作码
     */
    @Override
    public String getOperation() {
        requireActive();
        return request.get("operation").asString();
    }

    /**
     * 获取本次操作的账号主键。
     *
     * @return 账号主键
     */
    @Override
    public Long getUserId() {
        requireActive();
        return request.hasNonNull("userId") ? request.get("userId").asLong() : null;
    }

    /**
     * 判断本次调用是否获得安装管理员的授权。
     *
     * @param capability 宿主能力
     * @return 是否已授权
     */
    @Override
    public boolean isCapabilityGranted(PluginCapability capability) {
        requireActive();
        return request.get("grants").valueStream().anyMatch(code -> capability.getCode().equals(code.asString()));
    }

    /**
     * 读取当前账号有权查看的员工摘要。
     *
     * @param employeeIds 员工主键
     * @return 可见的员工摘要
     */
    @Override
    public List<EmployeeSummaryVO> getEmployeeSummariesByIds(List<Long> employeeIds) {
        requireCapability(PluginCapability.EMPLOYEE_SUMMARY_READ);
        return channel.exchange(Map.of("type", "employees", "ids", employeeIds)).valueStream()
                .map(item -> new EmployeeSummaryVO(item.get("id").asLong(), item.get("displayName").asString())).toList();
    }

    /**
     * 获取仅在当前调用内有效的组织服务。
     *
     * @return 受权限约束的部门查询
     */
    @Override
    public WhimOrganizationService getOrganizationService() {
        requireCapability(PluginCapability.ORGANIZATION_READ);
        return (name, status) -> {
            requireCapability(PluginCapability.ORGANIZATION_READ);
            ObjectNode query = channel.getMapper().createObjectNode().put("type", "departments");
            if (name != null) {
                query.put("name", name);
            }
            if (status != null) {
                query.put("status", status);
            }
            return channel.exchange(query).valueStream().map(this::getDepartment).toList();
        };
    }

    /**
     * 将宿主允许公开的部门字段还原为不可变节点。
     *
     * @param node 部门节点
     * @return 只读节点
     */
    private PluginDepartment getDepartment(JsonNode node) {
        return new PluginDepartment(node.get("id").asString(), node.get("name").asString(),
                node.path("children").valueStream().map(this::getDepartment).toList());
    }

    /**
     * 读取本次上传的文件名。
     *
     * @return 文件名或空值
     */
    @Override
    public String getUploadName() {
        requireActive();
        return request.path("_fileName").asString(null);
    }

    /**
     * 读取宿主已绑定到本次操作的附件键。
     *
     * @return 附件键或空值
     */
    @Override
    public String getUploadKey() {
        requireActive();
        return request.path("_fileKey").asString(null);
    }

    /**
     * 访问宿主数据前核对安装授权。
     *
     * @param capability 所需能力
     */
    void requireCapability(PluginCapability capability) {
        if (!isCapabilityGranted(capability)) {
            throw new PluginCallException(PluginErrorCode.CAPABILITY_NOT_GRANTED, "插件未获能力授权：" + capability.getCode());
        }
    }

    /**
     * 拒绝跨线程和跨请求复用上下文，包括继承作用域的子任务。
     */
    private void requireActive() {
        if (Thread.currentThread() != caller || !scope.isBound() || scope.get() != this) {
            throw new PluginCallException(PluginErrorCode.OPERATION_FORBIDDEN, "插件调用上下文已失效");
        }
    }
}
