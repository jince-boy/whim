ALTER TABLE installed_plugin
    ADD COLUMN active_plugin_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN runtime_grants TEXT NULL,
    ADD COLUMN runtime_program MEDIUMTEXT NULL,
    ADD COLUMN runtime_page MEDIUMTEXT NULL,
    ADD UNIQUE KEY uk_installed_plugin_active (active_plugin_id);

CREATE TABLE plugin_workspace (
    id BIGINT NOT NULL,
    plugin_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    database_image MEDIUMBLOB NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_plugin_workspace (plugin_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件私有数据库，与安装版本独立';

INSERT INTO sys_permission (id,parent_id,menu_name,perms,menu_type,sort,built_in)
VALUES (2403,2400,'管理插件启停和授权','system:plugin:configure',3,3,1);
