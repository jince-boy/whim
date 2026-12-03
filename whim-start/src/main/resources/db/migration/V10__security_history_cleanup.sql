-- 清空历史只影响管理列表；事件聚合键及关联封禁仍用于去重和回溯处置结果。
ALTER TABLE sys_security_event
    ADD COLUMN window_ends_at DATETIME(3) NULL COMMENT '命中时的统计窗口结束时间',
    ADD COLUMN history_cleared_at DATETIME(3) NULL COMMENT '从事件历史列表清理的时间',
    ADD INDEX idx_security_event_history (deleted, history_cleared_at, id);

-- V9 已为拒绝超额请求保存了准确的窗口边界，原有记录可直接按此时间清理。
UPDATE sys_security_event
SET window_ends_at = restriction_expires_at
WHERE action_type = 'REJECT' AND restriction_expires_at IS NOT NULL;

ALTER TABLE sys_security_ban
    ADD COLUMN history_cleared_at DATETIME(3) NULL COMMENT '从封禁历史列表清理的时间',
    ADD INDEX idx_security_ban_history (deleted, history_cleared_at, create_time, id);

INSERT INTO sys_permission (id, parent_id, menu_name, perms, menu_type, sort, built_in)
VALUES (2621, 2620, '清空安全事件历史', 'system:securityEvent:clean', 3, 1, 1),
       (2633, 2630, '清空封禁历史', 'system:securityBan:clean', 3, 3, 1);
