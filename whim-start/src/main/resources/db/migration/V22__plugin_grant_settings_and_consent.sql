-- 停用只保留权限选择。运行时仍只读取启用版本的 runtime_grants。
ALTER TABLE installed_plugin
    ADD COLUMN saved_grants TEXT NULL COMMENT '停用期间保存的权限选择，不授予运行权限';

-- 旧安装记录无法证明哪位管理员确认过风险，不从启用状态或审计字段推断同意。
CREATE TABLE plugin_risk_consent (
    id BIGINT NOT NULL,
    installation_id BIGINT NOT NULL,
    sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    create_by BIGINT NOT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_plugin_risk_consent (installation_id, create_by, sha256, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理员对特定插件安装包的风险确认';
