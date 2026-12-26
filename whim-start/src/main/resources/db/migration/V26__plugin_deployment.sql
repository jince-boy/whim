-- 部署日志独立于安装行锁，不设置指向安装记录的外键，避免迁移阶段的独立事务互相等待。
CREATE TABLE plugin_deployment (
    id BIGINT NOT NULL,
    plugin_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    installation_id BIGINT NOT NULL,
    sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    previous_digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    stage VARCHAR(16) NOT NULL,
    failure_reason VARCHAR(300) NULL,
    create_by BIGINT NULL,
    create_time DATETIME NOT NULL,
    update_by BIGINT NULL,
    update_time DATETIME NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    INDEX idx_plugin_deployment_stage (stage, deleted, id),
    INDEX idx_plugin_deployment_history (plugin_id, deleted, id)
);
