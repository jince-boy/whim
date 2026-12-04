INSERT INTO sys_dict_type (id, name, type, remark)
VALUES (2610, '安全处置方式', 'sys_security_action', '防护策略及安全事件共用的处置动作'),
       (2611, '安全事件风控状态', 'sys_security_restriction_status', '本次安全事件的处置状态'),
       (2612, '封禁状态', 'sys_security_ban_status', '全站 IP 封禁的当前状态'),
       (2613, '封禁来源', 'sys_security_ban_source', '自动策略或人工封禁'),
       (2614, '封禁期限类型', 'sys_security_ban_duration', '对应永久封禁标志');

INSERT INTO sys_dict_data (id, type, value, label, list_class, sort)
VALUES (26100, 'sys_security_action', 'LOG', '记录并放行', 'default', 0),
       (26101, 'sys_security_action', 'LIMIT', '请求限流', 'warning', 1),
       (26102, 'sys_security_action', 'REJECT', '拒绝超额请求', 'error', 2),
       (26103, 'sys_security_action', 'BLOCK', '全站限时封禁来源 IP', 'error', 3),
       (26104, 'sys_security_action', 'COOLDOWN', '账号冷却', 'warning', 4),
       (26110, 'sys_security_restriction_status', 'ACTIVE', '风控中', 'warning', 0),
       (26111, 'sys_security_restriction_status', 'ENDED', '已结束', 'default', 1),
       (26112, 'sys_security_restriction_status', 'RELEASED', '已提前解封', 'default', 2),
       (26113, 'sys_security_restriction_status', 'INACTIVE', '已失效', 'default', 3),
       (26114, 'sys_security_restriction_status', 'NONE', '仅记录', 'default', 4),
       (26115, 'sys_security_restriction_status', 'UNKNOWN', '状态未知', 'default', 5),
       (26120, 'sys_security_ban_status', 'ACTIVE', '生效中', 'warning', 0),
       (26121, 'sys_security_ban_status', 'RELEASED', '已解封', 'default', 1),
       (26122, 'sys_security_ban_status', 'EXPIRED', '已到期', 'default', 2),
       (26130, 'sys_security_ban_source', 'AUTO', '自动策略', 'info', 0),
       (26131, 'sys_security_ban_source', 'MANUAL', '人工封禁', 'default', 1),
       (26140, 'sys_security_ban_duration', 'false', '限时封禁', 'default', 0),
       (26141, 'sys_security_ban_duration', 'true', '永久封禁', 'warning', 1);
