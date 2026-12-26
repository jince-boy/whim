-- 只保留当前导航协议和宿主同库表模式。停用旧包，保留安装历史、归档和数据归属供管理员核对。
UPDATE installed_plugin
SET package_kind = 'retired', enabled = 0, active_plugin_id = NULL, runtime_page = NULL,
    runtime_grants = '[]', saved_grants = NULL, granted_capability_count = 0,
    runtime_error = '请用当前工程重新构建并安装插件'
WHERE deleted = 0 AND (
    package_kind <> 'java'
    OR (database_identity IS NOT NULL AND table_prefix IS NULL)
    OR CASE WHEN JSON_VALID(manifest) THEN JSON_CONTAINS_PATH(manifest, 'one', '$.navigation') ELSE 0 END = 0
);

-- 收回旧单页及其按钮，保留原有角色关联。仅认领同时匹配安装记录、工作区路径和权限前缀的节点。
UPDATE sys_permission page
JOIN installed_plugin installed ON installed.deleted = 0 AND installed.package_kind = 'retired'
    AND page.path = CONCAT('/plugins/', installed.plugin_id)
    AND page.perms LIKE CONCAT('plugin:', installed.plugin_id, ':%')
LEFT JOIN sys_permission button ON button.parent_id = page.id AND button.deleted = 0 AND button.built_in = 0
    AND button.menu_type = 3 AND button.plugin_id IS NULL
    AND button.perms LIKE CONCAT('plugin:', installed.plugin_id, ':%')
SET page.status = 1, page.plugin_id = installed.plugin_id, page.plugin_defaults = JSON_OBJECT('key', page.perms),
    button.status = 1, button.plugin_id = installed.plugin_id, button.plugin_defaults = JSON_OBJECT('key', button.perms)
WHERE page.deleted = 0 AND page.built_in = 0 AND page.plugin_id IS NULL
    AND page.menu_type = 2 AND page.component = 'plugin/workspace/index';

-- 同一标识已有新版运行时，其已登记的菜单仍然有效。
UPDATE sys_permission menu
SET menu.status = 1
WHERE menu.deleted = 0 AND menu.plugin_id IS NOT NULL AND menu.status = 0
  AND EXISTS (SELECT 1 FROM installed_plugin retired
              WHERE retired.plugin_id = menu.plugin_id AND retired.deleted = 0 AND retired.package_kind = 'retired')
  AND NOT EXISTS (SELECT 1 FROM installed_plugin active
                  WHERE active.active_plugin_id = menu.plugin_id AND active.deleted = 0 AND active.enabled = 1);
