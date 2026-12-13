-- 类型由业务自行命名，按原值区分大小写，已有角色保持未分类。
ALTER TABLE sys_role
    ADD COLUMN role_type VARCHAR(64) COLLATE utf8mb4_bin NULL COMMENT '自定义角色类型',
    ADD INDEX idx_role_type_deleted_status_sort (role_type, deleted, status, sort);
