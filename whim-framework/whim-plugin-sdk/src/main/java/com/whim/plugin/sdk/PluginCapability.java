package com.whim.plugin.sdk;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 平台可授予插件的能力，清单使用稳定的 code 逐项提出申请。
 */
@Getter
@RequiredArgsConstructor
public enum PluginCapability {

    /** 批量读取授权范围内员工的 ID 和显示名。 */
    EMPLOYEE_SUMMARY_READ("employee.summary.read"),
    /** 读取当前操作者可见的组织目录。 */
    ORGANIZATION_READ("organization.read"),
    PLUGIN_STORAGE("plugin.storage"),
    FILE_UPLOAD("files.upload"),
    FILE_DOWNLOAD("files.download"),
    /** 运行时必须在此前缀后附加清单中独立审批的目标标识。 */
    NETWORK_GET_PREFIX("network.get."),
    PLUGIN_PUBLIC("plugin.public");

    private final String code;
}
