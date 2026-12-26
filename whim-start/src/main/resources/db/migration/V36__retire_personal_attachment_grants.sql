-- 个人附件的写入与读取入口一同下线。不得将原个人文件或权限自动转换为可公开的业务附件。
UPDATE installed_plugin
SET package_kind = 'retired', enabled = 0, active_plugin_id = NULL, runtime_page = NULL,
    runtime_grants = '[]', saved_grants = NULL, granted_capability_count = 0,
    runtime_error = '请用当前工程重新构建并安装插件'
WHERE deleted = 0 AND package_kind = 'java'
  AND CASE WHEN JSON_VALID(manifest)
           THEN JSON_CONTAINS_PATH(manifest, 'one', '$.capabilities."attachment.read"')
           ELSE 0 END = 1;

-- 只关闭已退出运行的插件菜单，同标识下其他正在运行的版本不受影响。
UPDATE sys_permission menu
SET menu.status = 1
WHERE menu.deleted = 0 AND menu.plugin_id IS NOT NULL AND menu.status = 0
  AND EXISTS (SELECT 1 FROM installed_plugin retired
              WHERE retired.plugin_id = menu.plugin_id AND retired.deleted = 0 AND retired.package_kind = 'retired')
  AND NOT EXISTS (SELECT 1 FROM installed_plugin active
                  WHERE active.active_plugin_id = menu.plugin_id AND active.deleted = 0 AND active.enabled = 1);
