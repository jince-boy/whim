-- 仅撤销 V1 原始凭据。启动时在行锁内为待初始化账号生成本部署独有的临时密码。
ALTER TABLE sys_user ADD COLUMN initial_password BOOLEAN NOT NULL DEFAULT FALSE COMMENT '首次登录必须设置新密码';
UPDATE sys_user SET initial_password = TRUE, password = '!'
WHERE super_administrator = 1 AND deleted = 0 AND password = '$2b$10$COsGn7.KRbam1Wqquh3UMeBBT2XqzaQq64ozKGHeAqqchAhnWf6C.';

-- 秒级窗口仅用于突发请求。上限为 0 表示沿用固定时长。
ALTER TABLE sys_security_policy
    ADD COLUMN burst_seconds INT NOT NULL DEFAULT 10 COMMENT '突发窗口秒数',
    ADD COLUMN challenge_length INT NOT NULL DEFAULT 6 COMMENT '增强验证码长度',
    ADD COLUMN max_duration_minutes INT NOT NULL DEFAULT 0 COMMENT '逐级延长的上限分钟数',
    ADD COLUMN reset_minutes INT NOT NULL DEFAULT 60 COMMENT '处置结束后无再次触发的恢复分钟数';

INSERT INTO sys_dict_data (id, type, value, label, list_class, sort)
VALUES (26105, 'sys_security_action', 'CHALLENGE', '增强人机验证', 'warning', 5);
UPDATE sys_dict_data SET label = '暂停验证' WHERE type = 'sys_security_action' AND value = 'COOLDOWN';

INSERT INTO sys_security_policy
    (id, rule_code, rule_name, window_minutes, trigger_count, action_type, duration_minutes, rate_per_minute)
VALUES (5, 'CAPTCHA_BURST_RATE', '验证码短时刷新', 1, 5, 'REJECT', 1, 3),
       (6, 'CAPTCHA_FAILURE', '验证码连续错误', 5, 5, 'COOLDOWN', 2, 2),
       (7, 'CAPTCHA_RISK', '登录异常增强验证', 10, 3, 'CHALLENGE', 10, 3),
       (8, 'LOGIN_NAME_RATE', '登录名请求频率', 1, 10, 'REJECT', 1, 5),
       (9, 'TWO_FACTOR_RATE', '账号两步验证频率', 1, 8, 'REJECT', 1, 3);

-- 保留已有策略的启用状态、触发次数、首轮处置动作及基础时长。
UPDATE sys_security_policy
SET max_duration_minutes = CASE
    WHEN duration_minutes >= 360 THEN 1440 ELSE duration_minutes * 4 END
WHERE rule_code IN ('ACCOUNT_FAILURE', 'MULTI_FAILURE', 'CAPTCHA_FAILURE') AND deleted = 0;
