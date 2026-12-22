CREATE TABLE plugin_database_account (
    username VARCHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '宿主签发的临时账号',
    database_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '宿主连接端点和库名摘要',
    PRIMARY KEY (username),
    KEY idx_plugin_database_account_key (database_key)
) COMMENT='尚未回收的插件临时账号，不存储口令';
