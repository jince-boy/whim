-- 列表只读取展示字段，不为显示图标载入整份运行清单。旧包沿用宿主默认图标。
ALTER TABLE installed_plugin
    ADD COLUMN icon VARCHAR(64) NULL COMMENT '插件清单声明的 Lucide 图标名称';
