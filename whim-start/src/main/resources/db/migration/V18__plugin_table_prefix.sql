ALTER TABLE installed_plugin
    ADD COLUMN table_prefix VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '当前版本在宿主库中的专属表前缀',
    ADD UNIQUE KEY uk_installed_plugin_table_prefix (table_prefix, deleted);
