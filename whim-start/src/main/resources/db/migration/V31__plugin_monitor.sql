-- 普通角色的查看权限和解除熔断权限分别授予。
INSERT INTO sys_permission
    (id, parent_id, route_name, menu_name, perms, menu_type, path, component, sort, icon, built_in)
VALUES (4600, 300, 'MonitorPlugin', '插件监控', 'monitor:plugin:query', 2,
        '/monitor/plugin', 'plugin/monitor/index', 5, 'activity', 1);

INSERT INTO sys_permission (id, parent_id, menu_name, perms, menu_type, sort, built_in)
VALUES (4601, 4600, '解除插件熔断', 'monitor:plugin:reset', 3, 1, 1);
