-- 既有封禁保留期限、来源事件和解封历史；仍然有效的记录统一适用于全站。
ALTER TABLE sys_security_ban
    DROP INDEX idx_security_ban_match,
    DROP COLUMN entry_scope,
    MODIFY COLUMN expires_at DATETIME(3) NULL COMMENT '到期时间，NULL 表示永久',
    ADD INDEX idx_security_ban_match (address_family, deleted, released_at, expires_at, range_start, range_end),
    COMMENT = '全站 IP 封禁及解封历史';
