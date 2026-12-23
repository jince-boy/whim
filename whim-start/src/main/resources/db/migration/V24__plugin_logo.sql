-- 保存宿主重新编码的 PNG 缩略图，与菜单图标名称分开。历史安装没有图片时保持空值。
ALTER TABLE installed_plugin
    ADD COLUMN logo_png BLOB NULL COMMENT '插件 Logo 的 PNG 缩略图';
