ALTER TABLE installed_plugin
    ADD COLUMN attachment_owner_id BIGINT NULL COMMENT '随独立库迁移的业务附件所属安装记录';
