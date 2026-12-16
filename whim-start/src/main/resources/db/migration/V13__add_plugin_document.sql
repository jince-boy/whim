-- 原生插件的个人数据跨安装版本保留，归属由宿主的创建人填充，不能由插件传入。
CREATE TABLE plugin_document (
    id BIGINT NOT NULL,
    plugin_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    collection_name VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    title VARCHAR(128) NOT NULL,
    content MEDIUMTEXT NOT NULL,
    version INT NOT NULL DEFAULT 1,
    create_by BIGINT NOT NULL,
    create_time DATETIME(3) NOT NULL,
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    INDEX idx_plugin_document_owner (plugin_id, create_by, collection_name, deleted, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='原生插件个人文档';
