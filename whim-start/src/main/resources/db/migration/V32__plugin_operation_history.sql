ALTER TABLE plugin_deployment
    ADD COLUMN operation_type VARCHAR(32) NOT NULL DEFAULT '部署' COMMENT '管理操作',
    ADD COLUMN target_version VARCHAR(128) NULL COMMENT '操作时的插件版本';
