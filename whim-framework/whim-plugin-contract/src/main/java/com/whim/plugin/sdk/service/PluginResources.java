package com.whim.plugin.sdk.service;

import com.whim.plugin.sdk.HostOperation;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 由宿主执行的缓存、私有附件和在线通知操作。
 */
public interface PluginResources {
    /**
     * 读取当前用户的版本私有缓存。
     *
     * @param key 缓存键
     * @return 缓存值，未命中时为空
     */
    @HostOperation("cache.read")
    String getCache(String key);

    /**
     * 设置当前用户的版本私有缓存。
     *
     * @param key 缓存键
     * @param value 文本内容
     * @param seconds 有效秒数
     */
    @HostOperation("cache.write")
    void updateCache(String key, String value, int seconds);

    /**
     * 清理当前用户的一项版本私有缓存。
     *
     * @param key 缓存键
     * @return 是否删除了缓存
     */
    @HostOperation("cache.delete")
    boolean deleteCache(String key);

    /**
     * 读取本人在当前版本上传的个人附件。
     *
     * @param key 个人附件标识
     * @return 附件内容，最大 512 KiB
     */
    @HostOperation("attachment.read")
    byte[] getAttachment(String key);

    /**
     * 向当前登录账号发送插件文本事件。
     *
     * @param message 纯文本消息
     */
    @HostOperation("notification.send")
    void notifyCurrentUser(String message);
}
