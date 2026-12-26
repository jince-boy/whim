package com.whim.plugin.runtime.web;

import com.whim.plugin.runtime.archive.JavaPluginPackage;
import com.whim.plugin.runtime.development.PluginDevelopment;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * @author Jince
 * @date 2026/12/23
 * @description 按完整安装包摘要发布已启用的插件静态资源。
 */
@Service
@RequiredArgsConstructor
public class PluginSite {
    private final Optional<PluginDevelopment> development;
    private final Map<String, Map<String, byte[]>> published = new ConcurrentHashMap<>();

    /**
     * 获取当前版本相对接口前缀的资源目录，仅指定的本机工程使用开发服务器。
     *
     * @param digest 安装包摘要
     * @return 静态资源目录
     */
    public String getResourceBase(String digest) {
        if (development.isPresent() && development.get().matches(digest)) {
            return "http://127.0.0.1:5174/";
        }
        return "/pluginPublic/assets/" + digest + "/";
    }

    /**
     * 仅在启用事务提交后发布已验包的静态资源。
     *
     * @param release 已核验的发布包
     */
    public void publish(JavaPluginPackage release) {
        if (!release.getPages().isEmpty() && development.filter(local -> local.matches(release.getDigest())).isEmpty()) {
            published.put(release.getDigest(), release.getResources());
        }
    }

    /**
     * 撤销指定版本的所有静态资源。
     *
     * @param digest 归档摘要
     */
    public void revoke(String digest) {
        published.remove(digest);
    }

    /**
     * 仅从已发布版本的前端目录精确读取资源，禁止提供可直接打开的插件文档。
     *
     * @param digest 安装包摘要
     * @param path 以斜杠开头的资源路径
     * @return 静态资源内容，未发布或路径无效时返回空
     */
    public byte[] getAsset(String digest, String path) {
        Map<String, byte[]> files = published.get(digest);
        // 归档键已在安装时校验，禁止路径归一化和文件系统回退，迁移脚本不属于前端目录。
        if (files == null || !path.startsWith("/") || path.endsWith(".html")) {
            return null;
        }
        return files.get("frontend" + path);
    }
}
