ALTER TABLE installed_plugin
    ADD COLUMN data_state VARCHAR(16) NULL COMMENT '卸载后的数据状态：retained 保留，purging 待清理',
    ADD KEY idx_plugin_data_state (data_state, data_owner);

-- 旧版卸载只逻辑删除了安装记录。每个插件只接回最近一次的归属，不覆盖仍在用的数据。
UPDATE installed_plugin AS previous
LEFT JOIN installed_plugin AS newer
    ON newer.data_owner = previous.data_owner
    AND (newer.deleted = 0
        OR COALESCE(newer.delete_time, newer.create_time) > COALESCE(previous.delete_time, previous.create_time)
        OR (COALESCE(newer.delete_time, newer.create_time) = COALESCE(previous.delete_time, previous.create_time)
            AND newer.id > previous.id))
SET previous.data_state = 'retained'
WHERE previous.deleted <> 0 AND previous.package_kind = 'java'
    AND previous.data_owner = previous.plugin_id AND previous.table_prefix IS NOT NULL
    AND previous.database_identity IS NOT NULL AND newer.id IS NULL;
