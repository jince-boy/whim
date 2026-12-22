ALTER TABLE installed_plugin
    ADD COLUMN package_kind VARCHAR(16) NOT NULL DEFAULT 'legacy' COMMENT '安装时校验的包类型',
    ADD COLUMN runtime_error VARCHAR(300) NULL COMMENT '最近一次运行失败原因',
    ADD COLUMN data_owner VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '最后成功接管独立库的版本',
    ADD COLUMN database_identity CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '独立库端点与库名摘要',
    ADD UNIQUE KEY uk_installed_plugin_data_owner (data_owner, deleted),
    ADD UNIQUE KEY uk_installed_plugin_database (database_identity, deleted);
