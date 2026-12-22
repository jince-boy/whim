package com.whim.plugin.runtime;

import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.AccessDeniedException;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.entity.PluginAttachment;
import com.whim.plugin.sdk.service.PluginResources;
import com.whim.plugin.service.IInstalledPluginService;
import com.whim.plugin.support.PluginAttachmentStore;
import com.whim.sse.SseEventPublisher;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 在宿主侧执行有边界的资源操作，禁止跨用户、跨版本或自选存储位置。
 */
@Service
@RequiredArgsConstructor
public class PluginResourceService implements PluginResources {
    static final ScopedValue<String> DIGEST = ScopedValue.newInstance();
    private final AuthenticationContext authentication;
    private final PluginAttachmentStore attachments;
    private final ObjectProvider<IInstalledPluginService> installations;
    private final ObjectProvider<SseEventPublisher> events;
    private final RedissonClient redis;

    /**
     * 读取当前用户的版本私有缓存。
     *
     * @param key 缓存键
     * @return 缓存值，未命中时为空
     */
    @Override
    public String getCache(String key) {
        return getBucket(key).get();
    }

    /**
     * 设置当前用户的版本私有缓存。
     *
     * @param key 缓存键
     * @param value 文本内容
     * @param seconds 有效秒数
     */
    @Override
    public void updateCache(String key, String value, int seconds) {
        if (value == null || value.length() > 4096 || seconds < 1 || seconds > 3600) {
            throw new IllegalArgumentException("插件缓存最多 4096 个字符，有效期为 1 至 3600 秒");
        }
        getBucket(key).set(value, Duration.ofSeconds(seconds));
    }

    /**
     * 清理当前用户的一项版本私有缓存。
     *
     * @param key 缓存键
     * @return 是否删除了缓存
     */
    @Override
    public boolean deleteCache(String key) {
        return getBucket(key).delete();
    }

    /**
     * 读取本人在当前版本上传的个人附件。
     *
     * @param key 个人附件标识
     * @return 附件内容，最大 512 KiB
     */
    @Override
    public byte[] getAttachment(String key) {
        // 安装记录由归档摘要反查，插件既不能指定其他安装主键，也不能访问业务公开附件。
        InstalledPlugin installation = installations.getObject().lambdaQuery()
                .eq(InstalledPlugin::getSha256, DIGEST.get()).eq(InstalledPlugin::getEnabled, true).one();
        if (installation == null) {
            throw new AccessDeniedException("当前插件版本未启用");
        }
        PluginAttachment attachment = attachments.getAttachment(installation.getId(), key, false);
        return attachments.openAttachment(attachment).toByteArray(512 * 1024);
    }

    /**
     * 向当前登录账号发送插件文本事件。
     *
     * @param message 纯文本消息
     */
    @Override
    public void notifyCurrentUser(String message) {
        if (message == null || message.isBlank() || message.length() > 1000) {
            throw new IllegalArgumentException("插件通知需包含 1 至 1000 个字符");
        }
        // 事件名和收件人由宿主确定，不能广播或伪造系统事件。
        events.getObject().sendToUser(authentication.getUserId(), "plugin.message",
                Map.of("digest", DIGEST.get(), "message", message));
    }

    /**
     * 使用固定文本编解码器，防止插件控制宿主缓存反序列化类型。
     *
     * @param key 插件业务键
     * @return 当前用户和版本的缓存对象
     */
    private RBucket<String> getBucket(String key) {
        if (key == null || !key.matches("[a-zA-Z0-9_.-]{1,80}")) {
            throw new IllegalArgumentException("插件缓存键格式无效");
        }
        return redis.getBucket("plugin:cache:" + DIGEST.get() + ":" + authentication.getUserId() + ":" + key,
                StringCodec.INSTANCE);
    }
}
