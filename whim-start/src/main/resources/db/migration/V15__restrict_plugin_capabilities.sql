-- 旧版工作区可执行同源脚本，不能把旧授权沿用到新的声明式协议。保留安装归档和业务数据。
UPDATE sys_permission SET status = 1
WHERE deleted = 0 AND status = 0 AND (component = 'plugin/workspace/index' OR menu_type = 3)
  AND EXISTS (
      SELECT 1 FROM installed_plugin installed
      WHERE installed.deleted = 0 AND installed.enabled = 1
        AND sys_permission.perms LIKE CONCAT('plugin:', installed.plugin_id, ':%')
  );

UPDATE installed_plugin SET enabled = 0, active_plugin_id = NULL, runtime_grants = '[]',
    granted_capability_count = 0, runtime_page = NULL
WHERE deleted = 0;

CREATE TABLE plugin_attachment (
    id BIGINT NOT NULL,
    installation_id BIGINT NOT NULL,
    file_key CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    file_name VARCHAR(200) NOT NULL,
    platform VARCHAR(64) NOT NULL,
    config_name VARCHAR(128) NOT NULL,
    file_size BIGINT NOT NULL,
    business_file TINYINT NOT NULL,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_plugin_attachment_key (installation_id, file_key, deleted),
    KEY idx_plugin_attachment_quota (installation_id, deleted),
    CONSTRAINT fk_plugin_attachment_installation FOREIGN KEY (installation_id) REFERENCES installed_plugin (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='按安装记录隔离的插件附件索引';
