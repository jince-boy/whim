CREATE TABLE sys_security_policy (
    id BIGINT NOT NULL,
    rule_code VARCHAR(32) NOT NULL,
    rule_name VARCHAR(64) NOT NULL,
    window_minutes INT NOT NULL,
    trigger_count INT NOT NULL,
    action_type VARCHAR(16) NOT NULL,
    duration_minutes INT NOT NULL,
    rate_per_minute INT NOT NULL,
    notify_admin BOOLEAN NOT NULL DEFAULT FALSE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    revision INT NOT NULL DEFAULT 0,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_security_policy_code (rule_code, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='登录与验证码防护策略';

CREATE TABLE sys_security_event (
    id BIGINT NOT NULL,
    group_key CHAR(64) NOT NULL,
    rule_code VARCHAR(32) NOT NULL,
    rule_name VARCHAR(64) NOT NULL,
    ip_address VARCHAR(45) NOT NULL,
    username VARCHAR(128) NULL,
    action_type VARCHAR(16) NOT NULL,
    reason VARCHAR(255) NOT NULL,
    hit_count BIGINT NOT NULL,
    first_time DATETIME(3) NOT NULL,
    last_time DATETIME(3) NOT NULL,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_security_event_group (group_key, deleted),
    KEY idx_security_event_time (deleted, last_time, id),
    KEY idx_security_event_ip (ip_address, deleted, last_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='相同策略、目标及时间窗口的命中记录';

CREATE TABLE sys_security_ban (
    id BIGINT NOT NULL,
    address VARCHAR(64) NOT NULL,
    range_start VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    range_end VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    address_family INT NOT NULL,
    entry_scope VARCHAR(16) NOT NULL,
    event_id BIGINT NULL,
    reason VARCHAR(255) NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    released_at DATETIME(3) NULL,
    released_by BIGINT NULL,
    release_reason VARCHAR(255) NULL,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_security_ban_event (event_id),
    KEY idx_security_ban_match (entry_scope, address_family, deleted, released_at, expires_at),
    KEY idx_security_ban_address (address, deleted, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='自动或人工限时封禁及解封历史';

INSERT INTO sys_security_policy
    (id, rule_code, rule_name, window_minutes, trigger_count, action_type, duration_minutes, rate_per_minute)
VALUES (1, 'MULTI_FAILURE', '多账号登录失败', 5, 8, 'BLOCK', 30, 5),
       (2, 'ACCOUNT_FAILURE', '单账号验证失败', 10, 6, 'COOLDOWN', 5, 3),
       (3, 'LOGIN_RATE', '登录请求频繁', 1, 60, 'REJECT', 10, 5),
       (4, 'CAPTCHA_RATE', '验证码请求频繁', 1, 60, 'REJECT', 10, 3);

-- 普通角色由管理员显式授权，安全管理记录属于系统级数据。
INSERT INTO sys_permission (id, parent_id, route_name, menu_name, perms, menu_type, path, component, sort, icon, built_in)
VALUES (2600, 0, 'Security', '安全管理', NULL, 1, '/security', NULL, 9, 'shield', 1),
       (2610, 2600, 'SecurityPolicy', '防护策略', 'system:securityPolicy:page', 2, '/security/policy', 'security/policy/index', 1, 'sliders-horizontal', 1),
       (2620, 2600, 'SecurityEvent', '安全事件', 'system:securityEvent:page', 2, '/security/event', 'security/event/index', 2, 'activity', 1),
       (2630, 2600, 'SecurityBan', '封禁管理', 'system:securityBan:page', 2, '/security/ban', 'security/ban/index', 3, 'ban', 1);

INSERT INTO sys_permission (id, parent_id, menu_name, perms, menu_type, sort, built_in)
VALUES (2611, 2610, '修改防护策略', 'system:securityPolicy:update', 3, 1, 1),
       (2631, 2630, '手动封禁', 'system:securityBan:create', 3, 1, 1),
       (2632, 2630, '提前解封', 'system:securityBan:release', 3, 2, 1);
