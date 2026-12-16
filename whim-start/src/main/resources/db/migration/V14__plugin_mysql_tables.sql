-- API 3 的数据库结构由宿主审核并部署。旧安装、工作区快照和附件保留供迁移核对。
UPDATE sys_permission SET status = 1
WHERE deleted = 0 AND status = 0 AND (component = 'plugin/workspace/index' OR menu_type = 3)
  AND EXISTS (
      SELECT 1 FROM installed_plugin installed
      WHERE installed.deleted = 0 AND installed.enabled = 1
        AND sys_permission.perms LIKE CONCAT('plugin:', installed.plugin_id, ':%')
  );

UPDATE installed_plugin SET enabled = 0, active_plugin_id = NULL, runtime_grants = '[]',
    granted_capability_count = 0
WHERE enabled = 1 AND deleted = 0;

CREATE TABLE plugin_app_package_release (
    id BIGINT NOT NULL AUTO_INCREMENT,
    platform VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version_name VARCHAR(40) NOT NULL,
    version_code INT NOT NULL,
    minimum_version_code INT NOT NULL,
    release_notes VARCHAR(2000) NOT NULL,
    file_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    file_name VARCHAR(255) NULL,
    download_url VARCHAR(2048) NULL,
    status INT NOT NULL DEFAULT 0,
    revision INT NOT NULL DEFAULT 0,
    publish_time VARCHAR(19) NULL,
    create_by BIGINT NOT NULL,
    dept_id BIGINT NULL,
    create_time DATETIME(3) NOT NULL,
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_release_version (platform, version_code, deleted),
    KEY idx_release_current (platform, deleted, status, version_code),
    KEY idx_release_owner (create_by, deleted),
    KEY idx_release_department (dept_id, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='软件包发行记录';

CREATE TABLE plugin_app_package_platform (
    id BIGINT NOT NULL,
    platform VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    last_code INT NOT NULL DEFAULT 0,
    create_by BIGINT NOT NULL,
    dept_id BIGINT NULL,
    create_time DATETIME(3) NOT NULL,
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_release_platform (platform, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='平台历史最高发布版本码';

INSERT INTO plugin_app_package_platform (id, platform, create_by, create_time)
VALUES (1, 'HARMONY', 0, CURRENT_TIMESTAMP), (2, 'IOS', 0, CURRENT_TIMESTAMP),
       (3, 'ANDROID', 0, CURRENT_TIMESTAMP), (4, 'WINDOWS', 0, CURRENT_TIMESTAMP);

CREATE TABLE plugin_organization_directory_note (
    id BIGINT NOT NULL AUTO_INCREMENT,
    title VARCHAR(128) NOT NULL,
    content TEXT NOT NULL,
    version INT NOT NULL DEFAULT 1,
    create_by BIGINT NOT NULL,
    dept_id BIGINT NULL,
    create_time DATETIME(3) NOT NULL,
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_note_owner (create_by, deleted, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='组织目录个人备忘';

-- 只导入组织目录此前写入的 JSON 字符串，保留原表以便核查。
INSERT INTO plugin_organization_directory_note
    (id, title, content, version, create_by, create_time, update_by, update_time, delete_by, delete_time, deleted)
SELECT id, title, JSON_UNQUOTE(content), version, create_by, create_time, update_by, update_time,
       delete_by, delete_time, deleted FROM plugin_document
WHERE plugin_id = 'organizationDirectory' AND collection_name = 'personalNotes';
