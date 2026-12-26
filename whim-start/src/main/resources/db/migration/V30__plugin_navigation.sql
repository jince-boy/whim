-- 归属由插件生命周期登记，历史单页插件首次变更时按原路径和权限核实。
ALTER TABLE sys_permission
    ADD COLUMN plugin_id VARCHAR(64) NULL COMMENT '菜单所属插件标识',
    ADD COLUMN plugin_defaults TEXT NULL COMMENT '插件上次登记的菜单属性',
    ADD INDEX idx_permission_plugin (plugin_id, deleted);
