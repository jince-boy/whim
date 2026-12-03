-- 旧事件没有保存 Redis 窗口或处置期限，保留空值以免误报结束时间。
ALTER TABLE sys_security_event
    ADD COLUMN policy_revision INT NULL COMMENT '命中时的策略版本',
    ADD COLUMN restriction_key VARCHAR(160) NULL COMMENT '命中时的 Redis 计数或处置键',
    ADD COLUMN restriction_expires_at DATETIME(3) NULL COMMENT '本次窗口或限时处置的原定到期时间';
