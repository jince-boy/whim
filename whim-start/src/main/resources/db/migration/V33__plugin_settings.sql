-- 按安装版本独立保存，只允许编辑当前清单声明的类型和键。
ALTER TABLE installed_plugin ADD COLUMN settings_json TEXT NULL COMMENT '管理员确认的插件配置';
