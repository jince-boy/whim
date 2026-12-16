package com.whim.plugin.sdk;

import com.whim.plugin.sdk.model.vo.EmployeeSummaryVO;

import java.util.List;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 宿主为一次操作绑定的能力调用入口，仅在该次调用期间有效。
 */
public interface PluginCallContext {

    /**
     * 获取当前请求所属的插件标识，不能从操作参数中指定。
     *
     * @return 清单中的插件标识
     */
    String getPluginId();

    /**
     * 获取当前操作的本地操作码。
     *
     * @return 已授权的操作码
     */
    String getOperation();

    /**
     * 获取执行本次操作的系统账号标识。
     *
     * @return 当前账号主键，公开操作为空
     */
    Long getUserId();

    /**
     * 读取当前上传的原始文件名，由宿主独立验证保存位置。
     *
     * @return 当前操作未携带文件时返回 null
     */
    String getUploadName();

    /**
     * 获取本次上传由宿主分配的附件标识，标识不包含文件路径。
     *
     * @return 已获授权的上传标识，无文件时返回 null
     */
    String getUploadKey();

    /**
     * 查询本次调用所属插件当前是否获准使用指定能力，供插件调整可选功能。
     * 查询结果仅反映此刻的授权；后续业务调用仍由宿主重新鉴权。
     *
     * @param capability 平台定义的能力
     * @return 已声明且已获安装管理员批准时为 true
     */
    boolean isCapabilityGranted(PluginCapability capability);

    /**
     * 批量读取当前操作者可见的员工 ID 和显示名。宿主须在执行时检查插件状态、
     * 员工摘要授权和操作者权限。不可见或不存在的 ID 均省略，重复 ID 仅返回一次。
     *
     * @param employeeIds 待查询的员工 ID 列表，空列表表示无需查询
     * @return 按请求中首次出现的顺序排列的可见员工摘要
     * @throws PluginCallException 插件停用、能力未获批准或当前操作者无权使用该功能
     */
    List<EmployeeSummaryVO> getEmployeeSummariesByIds(List<Long> employeeIds);

    /**
     * 获取当前调用的组织目录能力。
     *
     * @return 使用当前操作者身份的部门查询服务
     */
    WhimOrganizationService getOrganizationService();
}
