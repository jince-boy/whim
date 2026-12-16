package com.whim.plugin.sdk;

import com.whim.plugin.sdk.service.OrganizationService;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 保留 0.1 插件构造器的类型签名，新插件可直接注入 OrganizationService。
 */
@FunctionalInterface
public interface WhimOrganizationService extends OrganizationService {
}
