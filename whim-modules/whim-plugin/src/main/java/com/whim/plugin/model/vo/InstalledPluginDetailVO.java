package com.whim.plugin.model.vo;

import lombok.Value;
import tools.jackson.databind.JsonNode;

import java.util.List;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 插件安装记录和独立保存的该版本清单。
 */
@Value
public class InstalledPluginDetailVO {
    InstalledPluginVO installation;
    JsonNode manifest;
    JsonNode grants;
    /** 仅表示当前管理员已对这条安装记录的同一归档明确确认风险。 */
    boolean riskAccepted;
    /** 启用前可检查的环境和版本冲突，检查期间不执行插件代码。 */
    List<String> activationIssues;
    String previousDigest;
    String activeVersion;
    /** 卸载后等待重新接管的版本，同摘要启用时自动接回。 */
    String retainedVersion;
    String runtimeError;
    JsonNode activeGrants;
}
