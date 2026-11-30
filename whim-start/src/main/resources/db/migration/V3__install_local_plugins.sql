CREATE TABLE installed_plugin (
    id BIGINT NOT NULL,
    plugin_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name VARCHAR(100) NOT NULL,
    sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    package_size BIGINT NOT NULL,
    manifest MEDIUMTEXT NOT NULL,
    enabled TINYINT NOT NULL DEFAULT 0,
    granted_capability_count INT NOT NULL DEFAULT 0,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_installed_plugin_version (plugin_id, version, deleted),
    KEY idx_installed_plugin_time (deleted, create_time, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='本地安装的插件版本';

CREATE TABLE plugin_package_part (
    id BIGINT NOT NULL,
    installation_id BIGINT NOT NULL,
    part_number INT NOT NULL,
    content MEDIUMBLOB NOT NULL,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_plugin_package_part (installation_id, part_number, deleted),
    CONSTRAINT fk_plugin_package_installation FOREIGN KEY (installation_id) REFERENCES installed_plugin (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件原始 ZIP 分块';

-- 平台管理操作只登记功能权限，普通角色由管理员显式授权。
INSERT INTO sys_permission
    (id, parent_id, route_name, menu_name, perms, menu_type, path, component, sort, icon, built_in)
VALUES
    (2400, 100, 'InstalledPlugins', '已安装插件', 'system:plugin:page', 2,
     '/plugin/installed', 'plugin/installed/index', 105, 'package', 1);

INSERT INTO sys_permission (id, parent_id, menu_name, perms, menu_type, sort, built_in)
VALUES (2401, 2400, '插件详情', 'system:plugin:detail', 3, 1, 1),
       (2402, 2400, '本地安装插件', 'system:plugin:install', 3, 2, 1);
