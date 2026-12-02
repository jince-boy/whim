package com.whim.core.auth;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 按来源 IP 判断站点访问权限。
 */
public interface IpAccessPolicy {

    /**
     * 校验当前请求的来源地址，被封禁时拒绝访问。
     *
     * @param address 容器确认的客户端地址
     */
    void checkIpAccess(String address);
}
