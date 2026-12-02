-- 保留菜单主键和路由，已有角色授权、按钮权限和收藏地址继续有效。
UPDATE sys_permission
SET parent_id = 0, menu_name = '插件市场'
WHERE id = 2400 AND perms = 'system:plugin:page' AND built_in = 1 AND deleted = 0;
