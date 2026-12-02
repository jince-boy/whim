-- 普通角色需显式取得卸载权限。
INSERT INTO sys_permission (id, parent_id, menu_name, perms, menu_type, sort, built_in)
VALUES (2404, 2400, '卸载插件版本', 'system:plugin:uninstall', 3, 4, 1);
