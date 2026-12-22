-- 只修复由旧版插件生成的路由名。保留菜单主键、角色授权和管理员自定义名称。
-- 若常规名称已由其他菜单占用，使用当前菜单主键生成独立的字母数字名称。
UPDATE sys_permission AS page
INNER JOIN installed_plugin AS plugin
    ON plugin.deleted = 0 AND page.path = CONCAT('/plugins/', plugin.plugin_id)
LEFT JOIN sys_permission AS occupied
    ON occupied.deleted = 0
    AND occupied.route_name = CONCAT('PluginPage', UPPER(LEFT(plugin.plugin_id, 1)), SUBSTRING(plugin.plugin_id, 2))
SET page.route_name = CASE
    WHEN occupied.id IS NULL THEN CONCAT('PluginPage', UPPER(LEFT(plugin.plugin_id, 1)), SUBSTRING(plugin.plugin_id, 2))
    ELSE CONCAT('PluginPage', page.id)
END
WHERE page.deleted = 0 AND page.built_in = 0 AND page.menu_type = 2
    AND page.component = 'plugin/workspace/index'
    AND page.route_name = CONCAT('Plugin_', plugin.plugin_id)
    AND page.perms LIKE CONCAT('plugin:', plugin.plugin_id, ':%');
