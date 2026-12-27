-- Whim 空库初始化，适用 MySQL 8.0.12 及以上版本。
-- 系统业务表主键由 MyBatis-Plus ASSIGN_ID 生成，业务实体逻辑删除，关联记录物理删除。
SET NAMES utf8mb4;

CREATE TABLE sys_dept (
    id BIGINT NOT NULL COMMENT '主键ID',
    parent_id BIGINT NOT NULL DEFAULT 0 COMMENT '父部门ID，0表示根节点',
    ancestors TEXT NOT NULL COMMENT '祖级部门ID路径，逗号分隔',
    dept_name VARCHAR(64) NOT NULL COMMENT '部门名称',
    dept_code VARCHAR(64) NOT NULL COMMENT '部门编码',
    leader_user_id BIGINT NULL COMMENT '负责人用户ID',
    phone VARCHAR(20) NULL COMMENT '联系电话',
    email VARCHAR(64) NULL COMMENT '邮箱',
    sort INT NOT NULL DEFAULT 0 COMMENT '排序值',
    status TINYINT NOT NULL DEFAULT 0 COMMENT '状态：0正常，1停用',
    remark VARCHAR(255) NULL COMMENT '备注',
    create_by BIGINT NULL COMMENT '创建人ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_by BIGINT NULL COMMENT '更新人ID',
    update_time DATETIME(3) NULL COMMENT '更新时间',
    delete_by BIGINT NULL COMMENT '删除人ID',
    delete_time DATETIME(3) NULL COMMENT '删除时间',
    deleted BIGINT NOT NULL DEFAULT 0 COMMENT '删除标识：0未删除，已删除时为本行主键ID',
    PRIMARY KEY (id),
    UNIQUE KEY uk_dept_parent_name (parent_id, dept_name, deleted)
        COMMENT '未删除的同级部门名称唯一',
    UNIQUE KEY uk_dept_code (dept_code, deleted)
        COMMENT '未删除的部门编码唯一',
    KEY idx_dept_parent (parent_id, deleted, status),
    KEY idx_dept_leader (leader_user_id, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='部门表';

CREATE TABLE sys_user (
    id BIGINT NOT NULL COMMENT '主键ID',
    username VARCHAR(32) NOT NULL COMMENT '用户名，统一小写且删除后不可重复使用',
    super_administrator TINYINT NOT NULL DEFAULT 0 COMMENT '超级管理员身份：0否、1是',
    password VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '密码哈希值',
    avatar VARCHAR(255) NULL COMMENT '头像URL',
    name VARCHAR(24) NOT NULL COMMENT '真实姓名',
    email VARCHAR(64) NULL COMMENT '邮箱',
    phone VARCHAR(20) NULL COMMENT '手机号码',
    gender TINYINT NOT NULL DEFAULT 0 COMMENT '性别字典编码',
    status TINYINT NOT NULL DEFAULT 0 COMMENT '状态：0正常，1停用',
    dept_id BIGINT NULL COMMENT '主部门ID，空表示未分配部门',
    remark VARCHAR(255) NULL COMMENT '备注',
    create_by BIGINT NULL COMMENT '创建人ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_by BIGINT NULL COMMENT '更新人ID',
    update_time DATETIME(3) NULL COMMENT '更新时间',
    delete_by BIGINT NULL COMMENT '删除人ID',
    delete_time DATETIME(3) NULL COMMENT '删除时间',
    deleted BIGINT NOT NULL DEFAULT 0 COMMENT '删除标识：0未删除，已删除时为本行主键ID',
    initial_password BOOLEAN NOT NULL DEFAULT FALSE COMMENT '首次登录必须设置新密码',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_username (username),
    KEY idx_user_dept (dept_id, deleted, status),
    CONSTRAINT chk_sys_user_super_administrator CHECK (super_administrator IN (0, 1)),
    CONSTRAINT fk_user_dept FOREIGN KEY (dept_id) REFERENCES sys_dept (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户表';

CREATE TABLE sys_user_two_factor (
    id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    encrypted_secret VARCHAR(512) NOT NULL COMMENT '加密的验证器密钥',
    last_step BIGINT NOT NULL COMMENT '已接受的最近动态码时间步',
    recovery_hash CHAR(64) NOT NULL COMMENT '一次性恢复码的 SHA-256 摘要',
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_two_factor (user_id, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户自行绑定的两步验证凭据';

CREATE TABLE sys_role (
    id BIGINT NOT NULL COMMENT '主键ID',
    role_name VARCHAR(32) NOT NULL COMMENT '角色名称',
    role_code VARCHAR(128) NOT NULL COMMENT '角色编码',
    data_scope TINYINT NOT NULL DEFAULT 5 COMMENT '数据范围：1全部，2自定义部门，3本部门，4本部门及下级，5本人',
    sort INT NOT NULL DEFAULT 0 COMMENT '排序值',
    status TINYINT NOT NULL DEFAULT 0 COMMENT '状态：0正常，1停用',
    remark VARCHAR(255) NULL COMMENT '备注',
    create_by BIGINT NULL COMMENT '创建人ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_by BIGINT NULL COMMENT '更新人ID',
    update_time DATETIME(3) NULL COMMENT '更新时间',
    delete_by BIGINT NULL COMMENT '删除人ID',
    delete_time DATETIME(3) NULL COMMENT '删除时间',
    deleted BIGINT NOT NULL DEFAULT 0 COMMENT '删除标识：0未删除，已删除时为本行主键ID',
    role_type VARCHAR(64) COLLATE utf8mb4_bin NULL COMMENT '自定义角色类型',
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_code (role_code, deleted)
        COMMENT '未删除的角色编码唯一',
    KEY idx_role_type_deleted_status_sort (role_type, deleted, status, sort)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色表';

CREATE TABLE sys_permission (
    id BIGINT NOT NULL COMMENT '主键ID',
    route_name VARCHAR(128) NULL COMMENT '路由名称',
    menu_name VARCHAR(64) NOT NULL COMMENT '菜单名称',
    perms VARCHAR(128) NULL COMMENT '操作权限码，可空；目录和外链不设置',
    built_in TINYINT NOT NULL DEFAULT 0 COMMENT '内置标志：0否，1是；内置定义不能改变授权语义，非核心节点允许删除',
    parent_id BIGINT NOT NULL DEFAULT 0 COMMENT '父菜单ID，0表示顶级菜单',
    menu_type TINYINT NOT NULL COMMENT '菜单类型：1目录，2菜单，3按钮，4外链，5内嵌页面',
    path VARCHAR(255) NULL COMMENT '路由路径、外链地址或内嵌地址',
    param VARCHAR(255) NULL COMMENT '路由参数',
    component VARCHAR(255) NULL COMMENT '前端组件路径',
    is_cache TINYINT NOT NULL DEFAULT 0 COMMENT '是否缓存：0不缓存，1缓存',
    sort INT NOT NULL DEFAULT 0 COMMENT '排序值',
    icon VARCHAR(128) NULL COMMENT '菜单图标',
    visible TINYINT NOT NULL DEFAULT 0 COMMENT '显示状态：0显示，1隐藏',
    status TINYINT NOT NULL DEFAULT 0 COMMENT '状态：0正常，1停用',
    remark VARCHAR(255) NULL COMMENT '备注',
    create_by BIGINT NULL COMMENT '创建人ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_by BIGINT NULL COMMENT '更新人ID',
    update_time DATETIME(3) NULL COMMENT '更新时间',
    delete_by BIGINT NULL COMMENT '删除人ID',
    delete_time DATETIME(3) NULL COMMENT '删除时间',
    deleted BIGINT NOT NULL DEFAULT 0 COMMENT '删除标识：0未删除，已删除时为本行主键ID',
    plugin_id VARCHAR(64) NULL COMMENT '菜单所属插件标识',
    plugin_defaults TEXT NULL COMMENT '插件上次登记的菜单属性',
    PRIMARY KEY (id),
    UNIQUE KEY uk_permission_perms (perms),
    UNIQUE KEY uk_menu_route (route_name, deleted)
        COMMENT '未删除的非空路由名称唯一',
    UNIQUE KEY uk_menu_path (path, deleted)
        COMMENT '未删除的非空路径唯一',
    KEY idx_permission_parent (parent_id, deleted, status),
    KEY idx_permission_plugin (plugin_id, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='菜单权限表';

CREATE TABLE sys_post (
    id BIGINT NOT NULL COMMENT '主键ID',
    dept_id BIGINT NULL COMMENT '所属部门ID，空表示全组织岗位',
    post_name VARCHAR(64) NOT NULL COMMENT '岗位名称',
    post_code VARCHAR(64) NOT NULL COMMENT '岗位编码',
    sort INT NOT NULL DEFAULT 0 COMMENT '排序值',
    status TINYINT NOT NULL DEFAULT 0 COMMENT '状态：0正常，1停用',
    remark VARCHAR(255) NULL COMMENT '备注',
    create_by BIGINT NULL COMMENT '创建人ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_by BIGINT NULL COMMENT '更新人ID',
    update_time DATETIME(3) NULL COMMENT '更新时间',
    delete_by BIGINT NULL COMMENT '删除人ID',
    delete_time DATETIME(3) NULL COMMENT '删除时间',
    deleted BIGINT NOT NULL DEFAULT 0 COMMENT '删除标识：0未删除，已删除时为本行主键ID',
    PRIMARY KEY (id),
    UNIQUE KEY uk_post_code (post_code, deleted)
        COMMENT '未删除的岗位编码唯一',
    KEY idx_post_dept (dept_id, deleted, status),
    KEY idx_post_creator (create_by, deleted),
    CONSTRAINT fk_post_dept FOREIGN KEY (dept_id) REFERENCES sys_dept (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='岗位表';

CREATE TABLE sys_config (
    id BIGINT NOT NULL COMMENT '主键ID',
    config_name VARCHAR(128) NOT NULL COMMENT '配置名称',
    config_key VARCHAR(128) NOT NULL COMMENT '配置键',
    value_type ENUM('TEXT', 'RADIO', 'JSON', 'IMAGE') NOT NULL DEFAULT 'TEXT' COMMENT '值类型',
    value_options JSON NULL COMMENT '单选项名称及存储值',
    config_value LONGTEXT NULL COMMENT '配置值',
    remark VARCHAR(255) NULL COMMENT '备注',
    built_in TINYINT NOT NULL DEFAULT 0 COMMENT '内置配置标志',
    create_by BIGINT NULL COMMENT '创建人ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_by BIGINT NULL COMMENT '更新人ID',
    update_time DATETIME(3) NULL COMMENT '更新时间',
    delete_by BIGINT NULL COMMENT '删除人ID',
    delete_time DATETIME(3) NULL COMMENT '删除时间',
    deleted BIGINT NOT NULL DEFAULT 0 COMMENT '删除标识：0未删除，已删除时为本行主键ID',
    PRIMARY KEY (id),
    UNIQUE KEY uk_config_key_deleted (config_key, deleted),
    KEY idx_config_category (built_in, deleted, id),
    CONSTRAINT chk_config_built_in CHECK (built_in IN (0, 1) AND (built_in = 0 OR deleted = 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统配置表';

CREATE TABLE sys_dict_type (
    id BIGINT NOT NULL COMMENT '主键ID',
    name VARCHAR(64) NOT NULL COMMENT '字典名称',
    type VARCHAR(128) NOT NULL COMMENT '字典类型编码',
    remark VARCHAR(255) NULL COMMENT '备注',
    create_by BIGINT NULL COMMENT '创建人ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_by BIGINT NULL COMMENT '更新人ID',
    update_time DATETIME(3) NULL COMMENT '更新时间',
    delete_by BIGINT NULL COMMENT '删除人ID',
    delete_time DATETIME(3) NULL COMMENT '删除时间',
    deleted BIGINT NOT NULL DEFAULT 0 COMMENT '删除标识：0未删除，已删除时为本行主键ID',
    PRIMARY KEY (id),
    UNIQUE KEY uk_dict_type_type (type, deleted)
        COMMENT '未删除的字典类型编码唯一'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统字典类型表';

CREATE TABLE sys_dict_data (
    id BIGINT NOT NULL COMMENT '主键ID',
    type VARCHAR(128) NOT NULL COMMENT '所属字典类型编码',
    label VARCHAR(128) NOT NULL COMMENT '字典标签',
    value VARCHAR(128) NOT NULL COMMENT '字典值',
    list_class VARCHAR(16) NOT NULL DEFAULT 'default' COMMENT '回显样式：default、primary、info、success、warning、error',
    sort INT NOT NULL DEFAULT 0 COMMENT '排序值',
    remark VARCHAR(255) NULL COMMENT '备注',
    create_by BIGINT NULL COMMENT '创建人ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_by BIGINT NULL COMMENT '更新人ID',
    update_time DATETIME(3) NULL COMMENT '更新时间',
    delete_by BIGINT NULL COMMENT '删除人ID',
    delete_time DATETIME(3) NULL COMMENT '删除时间',
    deleted BIGINT NOT NULL DEFAULT 0 COMMENT '删除标识：0未删除，已删除时为本行主键ID',
    PRIMARY KEY (id),
    UNIQUE KEY uk_dict_data_type_value (type, value, deleted)
        COMMENT '同一类型下未删除的字典值唯一',
    KEY idx_dict_data_type (type, deleted, sort, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统字典数据表';

CREATE TABLE sys_user_role (
    id BIGINT NOT NULL COMMENT '主键ID',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    role_id BIGINT NOT NULL COMMENT '角色ID',
    create_by BIGINT NULL COMMENT '创建人ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_by BIGINT NULL COMMENT '更新人ID',
    update_time DATETIME(3) NULL COMMENT '更新时间',
    delete_by BIGINT NULL COMMENT '删除人ID',
    delete_time DATETIME(3) NULL COMMENT '删除时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_role (user_id, role_id),
    KEY idx_user_role_role (role_id),
    CONSTRAINT fk_user_role_user FOREIGN KEY (user_id) REFERENCES sys_user (id),
    CONSTRAINT fk_user_role_role FOREIGN KEY (role_id) REFERENCES sys_role (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户角色关联表';

CREATE TABLE sys_user_post (
    id BIGINT NOT NULL COMMENT '主键ID',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    post_id BIGINT NOT NULL COMMENT '岗位ID',
    create_by BIGINT NULL COMMENT '创建人ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_by BIGINT NULL COMMENT '更新人ID',
    update_time DATETIME(3) NULL COMMENT '更新时间',
    delete_by BIGINT NULL COMMENT '删除人ID',
    delete_time DATETIME(3) NULL COMMENT '删除时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_post (user_id, post_id),
    KEY idx_user_post_post (post_id),
    CONSTRAINT fk_user_post_user FOREIGN KEY (user_id) REFERENCES sys_user (id),
    CONSTRAINT fk_user_post_post FOREIGN KEY (post_id) REFERENCES sys_post (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户岗位关联表';

CREATE TABLE sys_role_permission (
    id BIGINT NOT NULL COMMENT '主键ID',
    role_id BIGINT NOT NULL COMMENT '角色ID',
    permission_id BIGINT NOT NULL COMMENT '权限ID',
    create_by BIGINT NULL COMMENT '创建人ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_by BIGINT NULL COMMENT '更新人ID',
    update_time DATETIME(3) NULL COMMENT '更新时间',
    delete_by BIGINT NULL COMMENT '删除人ID',
    delete_time DATETIME(3) NULL COMMENT '删除时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_permission (role_id, permission_id),
    KEY idx_role_permission_permission (permission_id),
    CONSTRAINT fk_role_permission_role FOREIGN KEY (role_id) REFERENCES sys_role (id),
    CONSTRAINT fk_role_permission_permission FOREIGN KEY (permission_id) REFERENCES sys_permission (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色权限关联表';

CREATE TABLE sys_role_dept (
    id BIGINT NOT NULL COMMENT '主键ID',
    role_id BIGINT NOT NULL COMMENT '角色ID',
    dept_id BIGINT NOT NULL COMMENT '部门ID',
    create_by BIGINT NULL COMMENT '创建人ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_by BIGINT NULL COMMENT '更新人ID',
    update_time DATETIME(3) NULL COMMENT '更新时间',
    delete_by BIGINT NULL COMMENT '删除人ID',
    delete_time DATETIME(3) NULL COMMENT '删除时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_dept (role_id, dept_id),
    KEY idx_role_dept_dept (dept_id),
    CONSTRAINT fk_role_dept_role FOREIGN KEY (role_id) REFERENCES sys_role (id),
    CONSTRAINT fk_role_dept_dept FOREIGN KEY (dept_id) REFERENCES sys_dept (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色部门关联表';

CREATE TABLE sys_file_storage (
    id BIGINT NOT NULL,
    name VARCHAR(64) NOT NULL COMMENT '配置名称',
    platform VARCHAR(32) NOT NULL COMMENT 'local/minio/aliyunOss',
    base_path VARCHAR(512) NOT NULL DEFAULT '' COMMENT '本地绝对目录或对象前缀',
    endpoint VARCHAR(512) NOT NULL DEFAULT '',
    bucket VARCHAR(128) NOT NULL DEFAULT '',
    region VARCHAR(64) NOT NULL DEFAULT '',
    access_key VARCHAR(256) NOT NULL DEFAULT '',
    secret_cipher TEXT NOT NULL COMMENT 'JWE密文，不返回客户端',
    default_flag TINYINT NULL COMMENT '1默认，其他为NULL',
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0 COMMENT '0未删除，删除后为主键ID',
    PRIMARY KEY (id),
    UNIQUE KEY uk_file_storage_name (name, deleted),
    UNIQUE KEY uk_file_storage_default (default_flag, deleted),
    CONSTRAINT chk_file_storage_default CHECK (default_flag IS NULL OR default_flag = 1),
    CONSTRAINT chk_file_storage_platform CHECK (platform IN ('local', 'minio', 'aliyunOss'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文件存储配置';

CREATE TABLE sys_file (
    id BIGINT NOT NULL,
    storage_id BIGINT NOT NULL,
    storage_name VARCHAR(64) NOT NULL COMMENT '上传时的配置名称',
    platform VARCHAR(32) NOT NULL,
    upload_source VARCHAR(64) NOT NULL DEFAULT 'fileManagement' COMMENT '上传途径，关联sys_file_upload_source字典',
    file_name VARCHAR(512) NOT NULL COMMENT '存储文件名称，不含目录',
    original_name VARCHAR(255) NOT NULL,
    file_suffix VARCHAR(255) NOT NULL DEFAULT '' COMMENT '原文件后缀，不含点号',
    object_key VARCHAR(512) NOT NULL,
    file_size BIGINT NOT NULL,
    content_type VARCHAR(255) NOT NULL,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0 COMMENT '0未删除，删除后为主键ID',
    PRIMARY KEY (id),
    KEY idx_file_storage (storage_id, deleted, id),
    KEY idx_file_deleted (deleted, id),
    KEY idx_file_suffix (file_suffix, deleted, id),
    KEY idx_file_create_time (deleted, create_time, id),
    KEY idx_file_upload_source (upload_source, deleted, id),
    CONSTRAINT fk_file_storage FOREIGN KEY (storage_id) REFERENCES sys_file_storage (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文件记录';

CREATE TABLE sys_file_upload_task (
    id BIGINT NOT NULL,
    request_id CHAR(32) NOT NULL COMMENT '客户端幂等请求标识',
    storage_id BIGINT NOT NULL,
    object_key VARCHAR(512) NOT NULL,
    original_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(255) NOT NULL,
    file_size BIGINT NOT NULL,
    upload_source VARCHAR(64) NOT NULL,
    upload_id VARCHAR(2048) NULL COMMENT '存储端会话标识，不返回客户端',
    part_size INT NOT NULL,
    file_id BIGINT NULL COMMENT '已完成的文件记录，保证合并重试幂等',
    cancelled TINYINT NOT NULL DEFAULT 0,
    expires_at DATETIME(3) NOT NULL,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0 COMMENT '0未删除，删除后为主键ID',
    PRIMARY KEY (id),
    UNIQUE KEY uk_file_upload_request (create_by, request_id, deleted),
    KEY idx_file_upload_expiry (deleted, expires_at),
    KEY idx_file_upload_storage (storage_id, deleted, cancelled, file_id),
    CONSTRAINT fk_file_upload_storage FOREIGN KEY (storage_id) REFERENCES sys_file_storage (id),
    CONSTRAINT chk_file_upload_size CHECK (file_size > 0 AND part_size > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='可恢复文件上传任务';

CREATE TABLE sys_notice (
    id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL COMMENT '标题',
    notice_type TINYINT NOT NULL COMMENT '1通知，2公告，3系统',
    recipient_user_id BIGINT NULL COMMENT '系统消息收件人',
    content TEXT NOT NULL COMMENT '纯文本正文',
    content_html MEDIUMTEXT NULL COMMENT '清洗后的公告富文本，纯文本公告为空',
    status TINYINT NOT NULL COMMENT '0正常，1关闭',
    publish_time DATETIME(3) NULL COMMENT '最近一次发布时间',
    version INT NOT NULL DEFAULT 0 COMMENT '编辑版本',
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_notice_inbox (deleted, status, publish_time DESC, id DESC),
    KEY idx_notice_management (deleted, create_time DESC, id DESC),
    KEY idx_notice_category_inbox (deleted, status, notice_type, publish_time DESC, id DESC),
    KEY idx_notice_recipient_inbox (recipient_user_id, deleted, status, publish_time DESC, id DESC),
    KEY idx_notice_public_management (recipient_user_id, deleted, create_time DESC, id DESC),
    CONSTRAINT chk_notice_recipient CHECK (
        (notice_type IN (1, 2) AND recipient_user_id IS NULL) OR
        (notice_type = 3 AND recipient_user_id IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统通知公告';

CREATE TABLE sys_notice_read (
    id BIGINT NOT NULL,
    notice_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    read_version INT NOT NULL DEFAULT 0 COMMENT '用户已读的最新公告版本',
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '首次阅读时间',
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_notice_read_user (user_id, notice_id, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户公告阅读记录';

CREATE TABLE sys_home_page (
    id BIGINT NOT NULL,
    target_type TINYINT NOT NULL COMMENT '1用户，2角色，3部门，4全局',
    target_id BIGINT NOT NULL COMMENT '全局使用0',
    path VARCHAR(255) NOT NULL,
    component VARCHAR(255) NOT NULL,
    menu_id BIGINT NULL COMMENT '复用的菜单ID',
    priority INT NOT NULL DEFAULT 0 COMMENT '数值越小越优先',
    status TINYINT NOT NULL DEFAULT 0,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_home_target (target_type, target_id, deleted),
    KEY idx_home_path (path, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='首页配置';

CREATE TABLE sys_login_log (
    id BIGINT NOT NULL,
    username VARCHAR(32) NOT NULL COMMENT '提交登录的用户名',
    ip_address VARCHAR(45) NULL,
    login_location VARCHAR(255) NULL,
    browser VARCHAR(128) NULL,
    os VARCHAR(128) NULL,
    device_type VARCHAR(64) NULL,
    status TINYINT NOT NULL COMMENT '0成功，1失败',
    remark VARCHAR(255) NOT NULL COMMENT '认证结果说明',
    login_time DATETIME NOT NULL COMMENT '本次认证结果确定的时间',
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0 COMMENT '0未删除，删除后为主键ID',
    PRIMARY KEY (id),
    KEY idx_login_log_deleted_id (deleted, id),
    KEY idx_login_log_time (deleted, login_time, id),
    KEY idx_login_log_username (username, deleted, login_time, id),
    KEY idx_login_log_ip (ip_address, deleted, login_time, id),
    CONSTRAINT chk_login_log_status CHECK (status IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统登录日志';

CREATE TABLE sys_oper_log (
    id BIGINT NOT NULL,
    title VARCHAR(64) NOT NULL,
    log_type TINYINT NOT NULL,
    method_name VARCHAR(255) NULL,
    request_method VARCHAR(16) NULL,
    oper_name VARCHAR(32) NULL,
    oper_ip VARCHAR(45) NULL,
    oper_location VARCHAR(255) NULL,
    request_url VARCHAR(512) NULL,
    request_param TEXT NULL COMMENT '允许记录的业务字段',
    response_param TEXT NULL COMMENT '响应状态摘要',
    status TINYINT NOT NULL COMMENT '0成功，1失败',
    error_message VARCHAR(512) NULL,
    oper_time DATETIME NOT NULL,
    cost_time BIGINT NOT NULL COMMENT '耗时（毫秒）',
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0 COMMENT '0未删除，删除后为主键ID',
    PRIMARY KEY (id),
    KEY idx_oper_log_deleted_id (deleted, id),
    KEY idx_oper_log_time (deleted, oper_time, id),
    KEY idx_oper_log_name (oper_name, deleted, oper_time, id),
    CONSTRAINT chk_oper_log_status CHECK (status IN (0, 1)),
    CONSTRAINT chk_oper_log_type CHECK (log_type BETWEEN 0 AND 6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统操作日志';

-- 登录防护策略、事件和全站 IP 封禁。
CREATE TABLE sys_security_policy (
    id BIGINT NOT NULL,
    rule_code VARCHAR(32) NOT NULL,
    rule_name VARCHAR(64) NOT NULL,
    window_minutes INT NOT NULL,
    trigger_count INT NOT NULL,
    action_type VARCHAR(16) NOT NULL,
    duration_minutes INT NOT NULL,
    rate_per_minute INT NOT NULL,
    notify_admin BOOLEAN NOT NULL DEFAULT FALSE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    revision INT NOT NULL DEFAULT 0,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    burst_seconds INT NOT NULL DEFAULT 10 COMMENT '突发窗口秒数',
    challenge_length INT NOT NULL DEFAULT 6 COMMENT '增强验证码长度',
    max_duration_minutes INT NOT NULL DEFAULT 0 COMMENT '逐级延长的上限分钟数',
    reset_minutes INT NOT NULL DEFAULT 60 COMMENT '处置结束后无再次触发的恢复分钟数',
    PRIMARY KEY (id),
    UNIQUE KEY uk_security_policy_code (rule_code, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='登录与验证码防护策略';

CREATE TABLE sys_security_event (
    id BIGINT NOT NULL,
    group_key CHAR(64) NOT NULL,
    rule_code VARCHAR(32) NOT NULL,
    rule_name VARCHAR(64) NOT NULL,
    ip_address VARCHAR(45) NOT NULL,
    username VARCHAR(128) NULL,
    action_type VARCHAR(16) NOT NULL,
    reason VARCHAR(255) NOT NULL,
    hit_count BIGINT NOT NULL,
    first_time DATETIME(3) NOT NULL,
    last_time DATETIME(3) NOT NULL,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    policy_revision INT NULL COMMENT '命中时的策略版本',
    restriction_key VARCHAR(160) NULL COMMENT '命中时的 Redis 计数或处置键',
    restriction_expires_at DATETIME(3) NULL COMMENT '本次窗口或限时处置的原定到期时间',
    window_ends_at DATETIME(3) NULL COMMENT '命中时的统计窗口结束时间',
    history_cleared_at DATETIME(3) NULL COMMENT '从事件历史列表清理的时间',
    window_seconds INT NULL COMMENT '命中时的统计窗口秒数',
    trigger_count INT NULL COMMENT '命中时的触发阈值',
    duration_minutes INT NULL COMMENT '本轮处置时长，含逐级延长',
    rate_per_minute INT NULL COMMENT '限流期间每分钟请求配额',
    challenge_length INT NULL COMMENT '增强图形验证码位数',
    PRIMARY KEY (id),
    UNIQUE KEY uk_security_event_group (group_key, deleted),
    KEY idx_security_event_time (deleted, last_time, id),
    KEY idx_security_event_ip (ip_address, deleted, last_time),
    KEY idx_security_event_history (deleted, history_cleared_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='相同策略、目标及时间窗口的命中记录';

CREATE TABLE sys_security_ban (
    id BIGINT NOT NULL,
    address VARCHAR(64) NOT NULL,
    range_start VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    range_end VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    address_family INT NOT NULL,
    event_id BIGINT NULL,
    reason VARCHAR(255) NOT NULL,
    expires_at DATETIME(3) NULL COMMENT '到期时间，NULL 表示永久',
    released_at DATETIME(3) NULL,
    released_by BIGINT NULL,
    release_reason VARCHAR(255) NULL,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    history_cleared_at DATETIME(3) NULL COMMENT '从封禁历史列表清理的时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_security_ban_event (event_id),
    KEY idx_security_ban_address (address, deleted, create_time),
    KEY idx_security_ban_match (address_family, deleted, released_at, expires_at, range_start, range_end),
    KEY idx_security_ban_history (deleted, history_cleared_at, create_time, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='全站 IP 封禁及解封历史';

-- 插件安装、归档、附件和运行管理。
CREATE TABLE installed_plugin (
    id BIGINT NOT NULL,
    plugin_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name VARCHAR(100) NOT NULL,
    sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    package_size BIGINT NOT NULL,
    manifest MEDIUMTEXT NOT NULL,
    enabled TINYINT NOT NULL DEFAULT 0,
    granted_capability_count INT NOT NULL DEFAULT 0,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    active_plugin_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    runtime_grants TEXT NULL,
    runtime_program MEDIUMTEXT NULL,
    runtime_page MEDIUMTEXT NULL,
    package_kind VARCHAR(16) NOT NULL DEFAULT 'legacy' COMMENT '安装时校验的包类型',
    runtime_error VARCHAR(300) NULL COMMENT '最近一次运行失败原因',
    data_owner VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '最后成功接管独立库的版本',
    database_identity CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '独立库端点与库名摘要',
    attachment_owner_id BIGINT NULL COMMENT '随独立库迁移的业务附件所属安装记录',
    table_prefix VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '当前版本在宿主库中的专属表前缀',
    data_state VARCHAR(16) NULL COMMENT '卸载后的数据状态：retained 保留，purging 待清理',
    saved_grants TEXT NULL COMMENT '停用期间保存的权限选择，不授予运行权限',
    icon VARCHAR(64) NULL COMMENT '插件清单声明的 Lucide 图标名称',
    logo_png BLOB NULL COMMENT '插件 Logo 的 PNG 缩略图',
    install_source VARCHAR(12) NOT NULL DEFAULT 'local' COMMENT '安装渠道 market 官方市场，local 本地第三方',
    settings_json TEXT NULL COMMENT '管理员确认的插件配置',
    PRIMARY KEY (id),
    UNIQUE KEY uk_installed_plugin_version (plugin_id, version, deleted),
    UNIQUE KEY uk_installed_plugin_active (active_plugin_id),
    UNIQUE KEY uk_installed_plugin_data_owner (data_owner, deleted),
    UNIQUE KEY uk_installed_plugin_database (database_identity, deleted),
    UNIQUE KEY uk_installed_plugin_table_prefix (table_prefix, deleted),
    KEY idx_installed_plugin_time (deleted, create_time, id),
    KEY idx_plugin_data_state (data_state, data_owner)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='本地安装的插件版本';

CREATE TABLE plugin_package_part (
    id BIGINT NOT NULL,
    installation_id BIGINT NOT NULL,
    part_number INT NOT NULL,
    content MEDIUMBLOB NOT NULL,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_plugin_package_part (installation_id, part_number, deleted),
    CONSTRAINT fk_plugin_package_installation FOREIGN KEY (installation_id) REFERENCES installed_plugin (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='插件原始 ZIP 分块';

CREATE TABLE plugin_attachment (
    id BIGINT NOT NULL,
    installation_id BIGINT NOT NULL,
    file_key CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    file_name VARCHAR(200) NOT NULL,
    platform VARCHAR(64) NOT NULL,
    config_name VARCHAR(128) NOT NULL,
    file_size BIGINT NOT NULL,
    business_file TINYINT NOT NULL,
    create_by BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_plugin_attachment_key (installation_id, file_key, deleted),
    KEY idx_plugin_attachment_quota (installation_id, deleted),
    CONSTRAINT fk_plugin_attachment_installation FOREIGN KEY (installation_id) REFERENCES installed_plugin (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='按安装记录隔离的插件附件索引';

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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='管理员对特定插件安装包的风险确认';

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
    operation_type VARCHAR(32) NOT NULL DEFAULT '部署' COMMENT '管理操作',
    target_version VARCHAR(128) NULL COMMENT '操作时的插件版本',
    PRIMARY KEY (id),
    INDEX idx_plugin_deployment_stage (stage, deleted, id),
    INDEX idx_plugin_deployment_history (plugin_id, deleted, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 保留原有插件工作区、文档、账号登记和业务表的结构，以兼容已有数据格式。
CREATE TABLE plugin_workspace (
    id BIGINT NOT NULL,
    plugin_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    database_image MEDIUMBLOB NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_plugin_workspace (plugin_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='插件私有数据库，与安装版本独立';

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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='原生插件个人文档';

CREATE TABLE plugin_database_account (
    username VARCHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '宿主签发的临时账号',
    database_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '宿主连接端点和库名摘要',
    PRIMARY KEY (username),
    KEY idx_plugin_database_account_key (database_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='尚未回收的插件临时账号，不存储口令';

CREATE TABLE plugin_app_package_release (
    id BIGINT NOT NULL AUTO_INCREMENT,
    platform VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version_name VARCHAR(40) NOT NULL,
    version_code INT NOT NULL,
    minimum_version_code INT NOT NULL,
    release_notes VARCHAR(2000) NOT NULL,
    file_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    file_name VARCHAR(255) NULL,
    download_url VARCHAR(2048) NULL,
    status INT NOT NULL DEFAULT 0,
    revision INT NOT NULL DEFAULT 0,
    publish_time VARCHAR(19) NULL,
    create_by BIGINT NOT NULL,
    dept_id BIGINT NULL,
    create_time DATETIME(3) NOT NULL,
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_release_version (platform, version_code, deleted),
    KEY idx_release_current (platform, deleted, status, version_code),
    KEY idx_release_owner (create_by, deleted),
    KEY idx_release_department (dept_id, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='软件包发行记录';

CREATE TABLE plugin_app_package_platform (
    id BIGINT NOT NULL,
    platform VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    last_code INT NOT NULL DEFAULT 0,
    create_by BIGINT NOT NULL,
    dept_id BIGINT NULL,
    create_time DATETIME(3) NOT NULL,
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_release_platform (platform, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='平台历史最高发布版本码';

CREATE TABLE plugin_organization_directory_note (
    id BIGINT NOT NULL AUTO_INCREMENT,
    title VARCHAR(128) NOT NULL,
    content TEXT NOT NULL,
    version INT NOT NULL DEFAULT 1,
    create_by BIGINT NOT NULL,
    dept_id BIGINT NULL,
    create_time DATETIME(3) NOT NULL,
    update_by BIGINT NULL,
    update_time DATETIME(3) NULL,
    delete_by BIGINT NULL,
    delete_time DATETIME(3) NULL,
    deleted BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_note_owner (create_by, deleted, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='组织目录个人备忘';

-- MySQL 8.0.12 通过触发器校验基础业务表的字段取值和逻辑删除标识。
DELIMITER $$

-- 校验新增部门的业务字段和删除标识。
CREATE TRIGGER trg_sys_dept_validate_insert BEFORE INSERT ON sys_dept
FOR EACH ROW
BEGIN
    IF NOT (NEW.status IN (0, 1) AND NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '部门状态无效或删除标识不是0或本行主键ID';
    END IF;
END$$

-- 校验修改部门的业务字段和删除标识。
CREATE TRIGGER trg_sys_dept_validate_update BEFORE UPDATE ON sys_dept
FOR EACH ROW
BEGIN
    IF NOT (NEW.status IN (0, 1) AND NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '部门状态无效或删除标识不是0或本行主键ID';
    END IF;
END$$

-- 校验新增用户的业务字段和删除标识。
CREATE TRIGGER trg_sys_user_validate_insert BEFORE INSERT ON sys_user
FOR EACH ROW
BEGIN
    IF NOT (NEW.status IN (0, 1) AND NEW.gender BETWEEN 0 AND 2 AND NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '用户状态、性别无效或删除标识不是0或本行主键ID';
    END IF;
END$$

-- 校验修改用户的业务字段和删除标识。
CREATE TRIGGER trg_sys_user_validate_update BEFORE UPDATE ON sys_user
FOR EACH ROW
BEGIN
    IF NOT (NEW.status IN (0, 1) AND NEW.gender BETWEEN 0 AND 2 AND NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '用户状态、性别无效或删除标识不是0或本行主键ID';
    END IF;
END$$

-- 校验新增角色的业务字段和删除标识。
CREATE TRIGGER trg_sys_role_validate_insert BEFORE INSERT ON sys_role
FOR EACH ROW
BEGIN
    IF NOT (NEW.status IN (0, 1) AND NEW.data_scope BETWEEN 1 AND 5 AND NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '角色状态、数据范围无效或删除标识不是0或本行主键ID';
    END IF;
END$$

-- 校验修改角色的业务字段和删除标识。
CREATE TRIGGER trg_sys_role_validate_update BEFORE UPDATE ON sys_role
FOR EACH ROW
BEGIN
    IF NOT (NEW.status IN (0, 1) AND NEW.data_scope BETWEEN 1 AND 5 AND NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '角色状态、数据范围无效或删除标识不是0或本行主键ID';
    END IF;
END$$

-- 校验新增菜单权限的业务字段和删除标识。
CREATE TRIGGER trg_sys_permission_validate_insert BEFORE INSERT ON sys_permission
FOR EACH ROW
BEGIN
    IF NOT (NEW.status IN (0, 1) AND NEW.menu_type BETWEEN 1 AND 5
            AND NEW.built_in IN (0, 1) AND NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '菜单状态、类型、内置标志或删除标识无效';
    END IF;
    IF NEW.menu_type IN (1, 4, 5) AND NEW.perms IS NOT NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '目录、外链和内嵌页面不能设置权限码';
    END IF;
END$$

-- 校验修改菜单权限的业务字段和删除标识。
CREATE TRIGGER trg_sys_permission_validate_update BEFORE UPDATE ON sys_permission
FOR EACH ROW
BEGIN
    IF NOT (NEW.status IN (0, 1) AND NEW.menu_type BETWEEN 1 AND 5
            AND NEW.built_in IN (0, 1) AND NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '菜单状态、类型、内置标志或删除标识无效';
    END IF;
    IF NEW.menu_type IN (1, 4, 5) AND NEW.perms IS NOT NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '目录、外链和内嵌页面不能设置权限码';
    END IF;
END$$

-- 校验新增岗位的业务字段和删除标识。
CREATE TRIGGER trg_sys_post_validate_insert BEFORE INSERT ON sys_post
FOR EACH ROW
BEGIN
    IF NOT (NEW.status IN (0, 1) AND NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '岗位状态无效或删除标识不是0或本行主键ID';
    END IF;
END$$

-- 校验修改岗位的业务字段和删除标识。
CREATE TRIGGER trg_sys_post_validate_update BEFORE UPDATE ON sys_post
FOR EACH ROW
BEGIN
    IF NOT (NEW.status IN (0, 1) AND NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '岗位状态无效或删除标识不是0或本行主键ID';
    END IF;
END$$

-- 校验新增配置的业务字段和删除标识。
CREATE TRIGGER trg_sys_config_validate_insert BEFORE INSERT ON sys_config
FOR EACH ROW
BEGIN
    IF NOT (NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '配置删除标识只能为0或本行主键ID';
    END IF;
END$$

-- 校验修改配置的业务字段和删除标识。
CREATE TRIGGER trg_sys_config_validate_update BEFORE UPDATE ON sys_config
FOR EACH ROW
BEGIN
    IF NOT (NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '配置删除标识只能为0或本行主键ID';
    END IF;
END$$

-- 校验新增字典类型的删除标识。
CREATE TRIGGER trg_sys_dict_type_validate_insert BEFORE INSERT ON sys_dict_type
FOR EACH ROW
BEGIN
    IF NOT (NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '字典类型删除标识只能为0或本行主键ID';
    END IF;
END$$

-- 校验修改字典类型的删除标识。
CREATE TRIGGER trg_sys_dict_type_validate_update BEFORE UPDATE ON sys_dict_type
FOR EACH ROW
BEGIN
    IF NOT (NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '字典类型删除标识只能为0或本行主键ID';
    END IF;
END$$

-- 校验新增字典数据的删除标识和回显样式。
CREATE TRIGGER trg_sys_dict_data_validate_insert BEFORE INSERT ON sys_dict_data
FOR EACH ROW
BEGIN
    IF NOT (NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '字典数据删除标识只能为0或本行主键ID';
    END IF;
    IF NEW.list_class NOT IN ('default', 'primary', 'info', 'success', 'warning', 'error') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '字典数据回显样式无效';
    END IF;
END$$

-- 校验修改字典数据的删除标识和回显样式。
CREATE TRIGGER trg_sys_dict_data_validate_update BEFORE UPDATE ON sys_dict_data
FOR EACH ROW
BEGIN
    IF NOT (NEW.deleted IN (0, NEW.id)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '字典数据删除标识只能为0或本行主键ID';
    END IF;
    IF NEW.list_class NOT IN ('default', 'primary', 'info', 'success', 'warning', 'error') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '字典数据回显样式无效';
    END IF;
END$$

-- 新增通知时校验接收范围，兼容忽略 CHECK 约束的 MySQL 版本。
CREATE TRIGGER trg_sys_notice_validate_insert BEFORE INSERT ON sys_notice
FOR EACH ROW
BEGIN
    IF NOT ((NEW.notice_type IN (1, 2) AND NEW.recipient_user_id IS NULL)
            OR (NEW.notice_type = 3 AND NEW.recipient_user_id IS NOT NULL)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '通知和公告面向全员，系统消息必须指定收件人';
    END IF;
END$$

-- 修改通知时校验接收范围，兼容忽略 CHECK 约束的 MySQL 版本。
CREATE TRIGGER trg_sys_notice_validate_update BEFORE UPDATE ON sys_notice
FOR EACH ROW
BEGIN
    IF NOT ((NEW.notice_type IN (1, 2) AND NEW.recipient_user_id IS NULL)
            OR (NEW.notice_type = 3 AND NEW.recipient_user_id IS NOT NULL)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '通知和公告面向全员，系统消息必须指定收件人';
    END IF;
END$$

DELIMITER ;

START TRANSACTION;

-- 初始管理员直接使用账号身份授权，无需创建角色或授权关系。
INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort, status, create_by)
VALUES (1, 0, '0', '总部', 'DEPT_1', 0, 0, 1);

-- 仅登记待初始化状态，应用首次启动时生成本部署的临时密码，首次登录必须改密。
INSERT INTO sys_user (id, username, super_administrator, password, initial_password, name, dept_id, status, create_by)
VALUES (1, 'admin', 1, '!', TRUE, '超级管理员', 1, 0, 1);

-- 网站文本留空时沿用部署配置，登录验证码默认开启。
INSERT INTO sys_config
    (id, config_name, config_key, value_type, value_options, config_value, remark, built_in, create_by)
VALUES
    (1, '登录验证码', 'system.captcha.enabled', 'RADIO',
     JSON_ARRAY(JSON_OBJECT('label', '开启', 'value', 'true'), JSON_OBJECT('label', '关闭', 'value', 'false')),
     'true', '登录验证码开关', 1, 1),
    (2, '网站标题', 'system.site.title', 'TEXT', NULL, NULL, '登录页、导航及浏览器标签页使用的标题，留空沿用部署配置', 1, NULL),
    (3, '网站介绍', 'system.site.description', 'TEXT', NULL, NULL, '登录页和首页的网站介绍，留空沿用部署配置', 1, NULL),
    (4, '版权信息', 'system.site.copyright', 'TEXT', NULL, NULL, '登录页与后台页脚的版权信息，留空沿用部署配置', 1, NULL),
    (5, '系统 Logo', 'system.site.logo', 'IMAGE', NULL, NULL, '登录页与导航使用的标志，清空后恢复默认 Logo', 1, NULL),
    (6, '登录验证方式', 'system.captcha.types', 'TEXT', NULL, 'SLIDER,ROTATE,CONCAT,WORD_CLICK,ICON_CLICK',
     '单选固定题型，多选随机出题。仅在登录验证码开启时生效。', 1, NULL);

INSERT INTO sys_file_storage (id, name, platform, base_path, secret_cipher, default_flag)
VALUES (1, '本地存储', 'local', '/opt/data/file/', '', 1);

-- 最大时长为 0 时不逐级延长。保留已停用的增强验证策略，供历史事件关联。
INSERT INTO sys_security_policy
    (id, rule_code, rule_name, window_minutes, trigger_count, action_type, duration_minutes, rate_per_minute,
     max_duration_minutes, enabled, revision)
VALUES
    (1, 'MULTI_FAILURE', '多账号登录失败', 5, 8, 'BLOCK', 30, 5, 120, TRUE, 0),
    (2, 'ACCOUNT_FAILURE', '单账号验证失败', 10, 6, 'COOLDOWN', 5, 3, 20, TRUE, 0),
    (3, 'LOGIN_RATE', '登录请求频繁', 1, 60, 'REJECT', 10, 5, 0, TRUE, 0),
    (4, 'CAPTCHA_RATE', '验证码请求频繁', 1, 60, 'REJECT', 10, 3, 0, TRUE, 0),
    (5, 'CAPTCHA_BURST_RATE', '验证码短时刷新', 1, 5, 'REJECT', 1, 3, 0, TRUE, 0),
    (6, 'CAPTCHA_FAILURE', '验证码连续错误', 5, 5, 'COOLDOWN', 2, 2, 8, TRUE, 0),
    (7, 'CAPTCHA_RISK', '登录异常增强验证（历史）', 10, 3, 'CHALLENGE', 10, 3, 0, FALSE, 1),
    (8, 'LOGIN_NAME_RATE', '登录名请求频率', 1, 10, 'REJECT', 1, 5, 0, TRUE, 0),
    (9, 'TWO_FACTOR_RATE', '账号两步验证频率', 1, 8, 'REJECT', 1, 3, 0, TRUE, 0);

-- 先建立导航树，再在对应页面下注册可以单独授予的操作。
INSERT INTO sys_permission
    (id, parent_id, route_name, menu_name, perms, menu_type, path, component,
     is_cache, visible, sort, icon, built_in, remark, create_by)
VALUES
    (90, 0, 'home', '首页', 'system:home:view', 2, '/index', 'layout/default/index', 1, 0, 0, 'house', 1, '默认首页组件', 1),
    (100, 0, 'System', '系统管理', NULL, 1, '/system', NULL, 0, 0, 0, 'settings', 1, NULL, 1),
    (1000, 100, 'User', '用户管理', 'system:user:list', 2, '/system/user', 'system/user/index', 0, 0, 10, 'users', 1, NULL, 1),
    (1100, 100, 'Role', '角色管理', 'system:role:list', 2, '/system/role', 'system/role/index', 0, 0, 20, 'shield-check', 1, NULL, 1),
    (1200, 100, 'Dept', '部门管理', 'system:dept:list', 2, '/system/dept', 'system/dept/index', 0, 0, 30, 'network', 1, NULL, 1),
    (1300, 100, 'Post', '岗位管理', 'system:post:list', 2, '/system/post', 'system/post/index', 0, 0, 40, 'briefcase-business', 1, NULL, 1),
    (1500, 100, 'SysMenu', '菜单管理', 'system:menu:list', 2, '/system/menu', 'system/menu/index', 0, 0, 50, 'menu', 1, NULL, NULL),
    (2300, 100, 'HomePageManagement', '首页管理', 'system:homePage:page', 2, '/system/homePage', 'system/homePage/index', 0, 0, 60, 'house', 1, NULL, NULL),
    (1600, 100, 'SysDictType', '字典管理', 'system:dictType:page', 2, '/system/dictType', 'system/dictType/index', 0, 0, 70, 'book-open', 1, NULL, 1),
    (1700, 100, 'SysDictData', '字典数据', 'system:dictData:page', 2, '/system/dictData/:type', 'system/dictData/index', 0, 1, 71, 'database', 1, NULL, 1),
    (1800, 100, 'SysFile', '文件管理', 'system:file:page', 2, '/system/file', 'system/file/index', 0, 0, 80, 'folder-open', 1, NULL, 1),
    (1900, 100, 'SysConfig', '系统配置', 'system:config:page', 2, '/system/config', 'system/config/index', 0, 0, 90, 'sliders-horizontal', 1, NULL, NULL),
    (2100, 100, 'SysNotice', '通知公告', 'system:notice:page', 2, '/system/notice', 'system/notice/index', 0, 0, 100, 'bell', 1, NULL, NULL),
    (200, 100, 'LogManagement', '日志管理', NULL, 1, '/logs', NULL, 0, 0, 110, 'scroll-text', 1, NULL, NULL),
    (3100, 200, 'SysLoginLog', '登录日志', 'system:loginLog:page', 2, '/system/loginLog', 'system/loginLog/index', 0, 0, 0, 'log-in', 1, NULL, NULL),
    (3200, 200, 'SysOperLog', '操作日志', 'system:operLog:page', 2, '/system/operLog', 'system/operLog/index', 0, 0, 1, 'list', 1, NULL, NULL),
    (2600, 0, 'Security', '安全管理', NULL, 1, '/security', NULL, 0, 0, 9, 'shield', 1, NULL, NULL),
    (2610, 2600, 'SecurityPolicy', '防护策略', 'system:securityPolicy:page', 2, '/security/policy', 'security/policy/index', 0, 0, 1, 'sliders-horizontal', 1, NULL, NULL),
    (2620, 2600, 'SecurityEvent', '安全事件', 'system:securityEvent:page', 2, '/security/event', 'security/event/index', 0, 0, 2, 'activity', 1, NULL, NULL),
    (2630, 2600, 'SecurityBan', '封禁管理', 'system:securityBan:page', 2, '/security/ban', 'security/ban/index', 0, 0, 3, 'ban', 1, NULL, NULL),
    (300, 0, 'Monitor', '系统监控', NULL, 1, '/monitor', NULL, 0, 0, 10, 'activity', 1, NULL, NULL),
    (4100, 300, 'MonitorOnlineUser', '在线用户', 'monitor:onlineUser:page', 2, '/monitor/onlineUser', 'monitor/onlineUser/index', 0, 0, 0, 'users', 1, NULL, NULL),
    (4200, 300, 'MonitorCache', '缓存监控', 'monitor:cache:query', 2, '/monitor/cache', 'monitor/cache/index', 0, 0, 1, 'database', 1, NULL, NULL),
    (4300, 300, 'MonitorServer', '服务器监控', 'monitor:server:query', 2, '/monitor/server', 'monitor/server/index', 0, 0, 2, 'server', 1, NULL, NULL),
    (4400, 300, 'MonitorApi', '接口监控', 'monitor:api:query', 2, '/monitor/api', 'monitor/api/index', 0, 0, 3, 'activity', 1, NULL, NULL),
    (4500, 300, 'MonitorDatabase', '数据库监控', 'monitor:database:query', 2, '/monitor/database', 'monitor/database/index', 0, 0, 4, 'database', 1, NULL, NULL),
    (4600, 300, 'MonitorPlugin', '插件监控', 'monitor:plugin:query', 2, '/monitor/plugin', 'plugin/monitor/index', 0, 0, 5, 'activity', 1, NULL, NULL),
    (4700, 300, NULL, '任务调度中心', NULL, 5, 'http://127.0.0.1:8800/snail-job/', NULL, 0, 0, 6, 'clock', 1, NULL, NULL),
    (2499, 0, 'PluginRoot', '插件', NULL, 1, '/plugins', NULL, 0, 0, 104, 'puzzle', 1, NULL, NULL),
    (2400, 0, 'InstalledPlugins', '插件市场', 'system:plugin:page', 2, '/plugin/installed', 'plugin/installed/index', 0, 0, 105, 'package', 1, NULL, NULL);

INSERT INTO sys_permission
    (id, parent_id, menu_name, perms, menu_type, sort, built_in, create_by)
VALUES
    (1001, 1000, '用户详情', 'system:user:detail', 3, 1, 1, 1),
    (1002, 1000, '创建用户', 'system:user:create', 3, 2, 1, 1),
    (1003, 1000, '修改用户', 'system:user:update', 3, 3, 1, 1),
    (1006, 1000, '重置密码', 'system:user:resetPassword', 3, 6, 1, 1),
    (1007, 1000, '删除用户', 'system:user:delete', 3, 7, 1, 1),
    (1008, 1000, '用户角色查询', 'system:userRole:list', 3, 8, 1, 1),
    (1009, 1000, '用户角色分配', 'system:userRole:assign', 3, 9, 1, 1),
    (1101, 1100, '创建角色', 'system:role:create', 3, 1, 1, 1),
    (1102, 1100, '修改角色', 'system:role:update', 3, 2, 1, 1),
    (1103, 1100, '角色状态', 'system:role:status', 3, 3, 1, 1),
    (1104, 1100, '删除角色', 'system:role:delete', 3, 4, 1, 1),
    (1105, 1100, '角色数据范围查询', 'system:role:dataScope:list', 3, 5, 1, 1),
    (1106, 1100, '角色数据范围配置', 'system:role:dataScope:assign', 3, 6, 1, 1),
    (1107, 1100, '角色权限查询', 'system:rolePermission:list', 3, 7, 1, 1),
    (1108, 1100, '角色权限分配', 'system:rolePermission:assign', 3, 8, 1, 1),
    (1109, 1100, '角色详情', 'system:role:detail', 3, 9, 1, 1),
    (1110, 1100, '角色用户查询', 'system:roleUser:list', 3, 10, 1, NULL),
    (1111, 1100, '角色用户分配', 'system:roleUser:assign', 3, 11, 1, NULL),
    (1201, 1200, '创建部门', 'system:dept:create', 3, 1, 1, 1),
    (1202, 1200, '修改部门', 'system:dept:update', 3, 2, 1, 1),
    (1204, 1200, '删除部门', 'system:dept:delete', 3, 4, 1, 1),
    (1301, 1300, '岗位详情', 'system:post:detail', 3, 1, 1, 1),
    (1302, 1300, '创建岗位', 'system:post:create', 3, 2, 1, 1),
    (1303, 1300, '修改岗位', 'system:post:update', 3, 3, 1, 1),
    (1305, 1300, '删除岗位', 'system:post:delete', 3, 5, 1, 1),
    (1501, 1500, '菜单详情', 'system:menu:detail', 3, 1, 1, NULL),
    (1502, 1500, '新增菜单', 'system:menu:create', 3, 2, 1, NULL),
    (1503, 1500, '修改菜单', 'system:menu:update', 3, 3, 1, NULL),
    (1504, 1500, '删除菜单', 'system:menu:delete', 3, 4, 1, NULL),
    (2301, 2300, '新增首页配置', 'system:homePage:add', 3, 1, 1, NULL),
    (2302, 2300, '修改首页配置', 'system:homePage:update', 3, 2, 1, NULL),
    (2303, 2300, '删除首页配置', 'system:homePage:delete', 3, 3, 1, NULL),
    (1601, 1600, '字典详情', 'system:dictType:detail', 3, 1, 1, 1),
    (1602, 1600, '新增字典', 'system:dictType:add', 3, 2, 1, 1),
    (1603, 1600, '修改字典', 'system:dictType:update', 3, 3, 1, 1),
    (1604, 1600, '删除字典', 'system:dictType:delete', 3, 4, 1, 1),
    (1605, 1600, '导出字典', 'system:dictType:export', 3, 5, 1, 1),
    (1606, 1600, '重置字典缓存', 'system:dictType:reset', 3, 6, 1, 1),
    (1701, 1700, '字典数据详情', 'system:dictData:detail', 3, 1, 1, 1),
    (1702, 1700, '新增字典数据', 'system:dictData:add', 3, 2, 1, 1),
    (1703, 1700, '修改字典数据', 'system:dictData:update', 3, 3, 1, 1),
    (1704, 1700, '删除字典数据', 'system:dictData:delete', 3, 4, 1, 1),
    (1705, 1700, '导出字典数据', 'system:dictData:export', 3, 5, 1, 1),
    (1801, 1800, '上传文件', 'system:file:upload', 3, 1, 1, 1),
    (1802, 1800, '下载文件', 'system:file:download', 3, 2, 1, 1),
    (1803, 1800, '删除文件', 'system:file:delete', 3, 3, 1, 1),
    (1804, 1800, '存储配置查询', 'system:file:storageList', 3, 4, 1, 1),
    (1805, 1800, '新增存储配置', 'system:file:addStorage', 3, 5, 1, 1),
    (1806, 1800, '修改存储配置', 'system:file:updateStorage', 3, 6, 1, 1),
    (1807, 1800, '切换默认存储', 'system:file:defaultStorage', 3, 7, 1, 1),
    (1808, 1800, '删除存储配置', 'system:file:deleteStorage', 3, 8, 1, 1),
    (1901, 1900, '新增自定义配置', 'system:config:create', 3, 1, 1, NULL),
    (1902, 1900, '修改配置', 'system:config:update', 3, 2, 1, NULL),
    (1903, 1900, '删除自定义配置', 'system:config:delete', 3, 3, 1, NULL),
    (1904, 1900, '刷新配置缓存', 'system:config:refreshCache', 3, 4, 1, NULL),
    (2101, 2100, '公告详情', 'system:notice:detail', 3, 1, 1, NULL),
    (2102, 2100, '新增公告', 'system:notice:add', 3, 2, 1, NULL),
    (2103, 2100, '修改公告', 'system:notice:update', 3, 3, 1, NULL),
    (2104, 2100, '删除公告', 'system:notice:delete', 3, 4, 1, NULL),
    (2401, 2400, '插件详情', 'system:plugin:detail', 3, 1, 1, NULL),
    (2402, 2400, '本地安装插件', 'system:plugin:install', 3, 2, 1, NULL),
    (2403, 2400, '管理插件启停和授权', 'system:plugin:configure', 3, 3, 1, NULL),
    (2404, 2400, '卸载插件版本', 'system:plugin:uninstall', 3, 4, 1, NULL),
    (2611, 2610, '修改防护策略', 'system:securityPolicy:update', 3, 1, 1, NULL),
    (2621, 2620, '清空安全事件历史', 'system:securityEvent:clean', 3, 1, 1, NULL),
    (2631, 2630, '手动封禁', 'system:securityBan:create', 3, 1, 1, NULL),
    (2632, 2630, '提前解封', 'system:securityBan:release', 3, 2, 1, NULL),
    (2633, 2630, '清空封禁历史', 'system:securityBan:clean', 3, 3, 1, NULL),
    (3101, 3100, '导出登录日志', 'system:loginLog:export', 3, 1, 1, NULL),
    (3102, 3100, '删除登录日志', 'system:loginLog:delete', 3, 2, 1, NULL),
    (3103, 3100, '清空登录日志', 'system:loginLog:clean', 3, 3, 1, NULL),
    (3201, 3200, '操作日志详情', 'system:operLog:detail', 3, 1, 1, NULL),
    (3202, 3200, '导出操作日志', 'system:operLog:export', 3, 2, 1, NULL),
    (3203, 3200, '删除操作日志', 'system:operLog:delete', 3, 3, 1, NULL),
    (3204, 3200, '清空操作日志', 'system:operLog:clean', 3, 4, 1, NULL),
    (4101, 4100, '强制下线', 'monitor:onlineUser:kickout', 3, 0, 1, NULL),
    (4601, 4600, '解除插件熔断', 'monitor:plugin:reset', 3, 1, 1, NULL);

-- 默认首页复用内置首页菜单，访问路径为 /index。
INSERT INTO sys_home_page (id, target_type, target_id, path, component, menu_id, priority, status)
VALUES (1, 4, 0, '/index', 'home/index', 90, 0, 0);

INSERT INTO sys_dict_type
    (id, name, type, remark, create_by)
VALUES
    (2000, '菜单类型', 'sys_menu_type', '对应菜单类型编码：1目录，2菜单，3按钮，4外链，5内嵌页面', 1),
    (2001, '通用状态', 'sys_common_status', '通用启停状态：0启用，1停用，供菜单、部门、岗位、用户等业务共用', 1),
    (2002, '显示状态', 'sys_visible_status', '通用显示状态：0显示，1隐藏，供可见性配置共用', 1),
    (2003, '菜单缓存状态', 'sys_menu_cache', '对应页面缓存配置：0不缓存，1缓存', 1),
    (2004, '用户性别', 'sys_user_gender', '用户性别：0未知，1男，2女', 1),
    (2005, '文件存储类型', 'sys_file_storage_platform', '文件模块支持的存储类型', 1),
    (2006, '文件上传途径', 'sys_file_upload_source', '文件所属业务上传入口，与存储平台和文件类型无关', 1),
    (2007, '角色数据范围', 'sys_role_data_scope', '每个角色的全部操作共用同一个数据范围', 1),
    (2008, '执行结果', 'sys_result_status', '0成功，1失败', 1),
    (2009, '操作类型', 'sys_oper_type', '系统操作日志使用的业务操作类型', 1),
    (2010, '公告类型', 'sys_notice_type', NULL, NULL),
    (2011, '公告状态', 'sys_notice_status', NULL, NULL),
    (2012, '配置值类型', 'sys_config_value_type', NULL, NULL),
    (2300, '首页关联类型', 'sys_home_target_type', NULL, NULL),
    (2610, '安全处置方式', 'sys_security_action', '防护策略及安全事件共用的处置动作', NULL),
    (2611, '安全事件风控状态', 'sys_security_restriction_status', '本次安全事件的处置状态', NULL),
    (2612, '封禁状态', 'sys_security_ban_status', '全站 IP 封禁的当前状态', NULL),
    (2613, '封禁来源', 'sys_security_ban_source', '自动策略或人工封禁', NULL),
    (2614, '封禁期限类型', 'sys_security_ban_duration', '对应永久封禁标志', NULL),
    (2620, '登录验证方式', 'sys_captcha_type', '登录验证码允许随机签发的题型', NULL);

INSERT INTO sys_dict_data
    (id, type, label, value, list_class, sort, create_by)
VALUES
    (20000, 'sys_menu_type', '目录', '1', 'info', 0, 1),
    (20001, 'sys_menu_type', '菜单', '2', 'success', 1, 1),
    (20002, 'sys_menu_type', '按钮', '3', 'warning', 2, 1),
    (20003, 'sys_menu_type', '外链', '4', 'primary', 3, 1),
    (20004, 'sys_menu_type', 'iframe', '5', 'info', 4, 1),
    (20010, 'sys_common_status', '启用', '0', 'success', 0, 1),
    (20011, 'sys_common_status', '停用', '1', 'error', 1, 1),
    (20020, 'sys_visible_status', '显示', '0', 'success', 0, 1),
    (20021, 'sys_visible_status', '隐藏', '1', 'warning', 1, 1),
    (20030, 'sys_menu_cache', '不缓存', '0', 'default', 0, 1),
    (20031, 'sys_menu_cache', '缓存', '1', 'success', 1, 1),
    (20040, 'sys_user_gender', '未知', '0', 'default', 0, 1),
    (20041, 'sys_user_gender', '男', '1', 'info', 1, 1),
    (20042, 'sys_user_gender', '女', '2', 'warning', 2, 1),
    (20050, 'sys_file_storage_platform', '本地存储', 'local', 'default', 0, 1),
    (20051, 'sys_file_storage_platform', 'MinIO', 'minio', 'info', 1, 1),
    (20052, 'sys_file_storage_platform', '阿里云 OSS', 'aliyunOss', 'warning', 2, 1),
    (20060, 'sys_file_upload_source', '文件管理', 'fileManagement', 'default', 0, 1),
    (20061, 'sys_file_upload_source', '用户头像', 'userAvatar', 'default', 1, 1),
    (20062, 'sys_file_upload_source', '公告图片', 'noticeImage', 'info', 2, NULL),
    (20063, 'sys_file_upload_source', '配置图片', 'configImage', 'info', 3, NULL),
    (20070, 'sys_role_data_scope', '全部数据', '1', 'primary', 0, 1),
    (20071, 'sys_role_data_scope', '自定义部门', '2', 'info', 1, 1),
    (20072, 'sys_role_data_scope', '本部门', '3', 'default', 2, 1),
    (20073, 'sys_role_data_scope', '本部门及下级部门', '4', 'default', 3, 1),
    (20074, 'sys_role_data_scope', '仅本人', '5', 'default', 4, 1),
    (20080, 'sys_result_status', '成功', '0', 'success', 0, 1),
    (20081, 'sys_result_status', '失败', '1', 'error', 1, 1),
    (20090, 'sys_oper_type', '新增', '0', 'success', 0, 1),
    (20091, 'sys_oper_type', '修改', '1', 'info', 1, 1),
    (20092, 'sys_oper_type', '删除', '2', 'error', 2, 1),
    (20093, 'sys_oper_type', '导出', '3', 'primary', 3, 1),
    (20094, 'sys_oper_type', '导入', '4', 'primary', 4, 1),
    (20095, 'sys_oper_type', '其他', '5', 'default', 5, 1),
    (20096, 'sys_oper_type', '清空', '6', 'warning', 6, 1),
    (20100, 'sys_notice_type', '通知', '1', 'info', 0, NULL),
    (20101, 'sys_notice_type', '公告', '2', 'primary', 1, NULL),
    (20102, 'sys_notice_type', '系统', '3', 'info', 2, NULL),
    (20110, 'sys_notice_status', '正常', '0', 'success', 0, NULL),
    (20111, 'sys_notice_status', '关闭', '1', 'default', 1, NULL),
    (20120, 'sys_config_value_type', '文本', 'TEXT', 'default', 0, NULL),
    (20121, 'sys_config_value_type', '单选', 'RADIO', 'info', 1, NULL),
    (20122, 'sys_config_value_type', 'JSON', 'JSON', 'warning', 2, NULL),
    (20123, 'sys_config_value_type', '图片', 'IMAGE', 'success', 3, NULL),
    (23001, 'sys_home_target_type', '用户', '1', 'info', 1, NULL),
    (23002, 'sys_home_target_type', '角色', '2', 'primary', 2, NULL),
    (23003, 'sys_home_target_type', '部门', '3', 'success', 3, NULL),
    (23004, 'sys_home_target_type', '全局默认', '4', 'default', 4, NULL),
    (26100, 'sys_security_action', '记录并放行', 'LOG', 'default', 0, NULL),
    (26101, 'sys_security_action', '请求限流', 'LIMIT', 'warning', 1, NULL),
    (26102, 'sys_security_action', '拒绝超额请求', 'REJECT', 'error', 2, NULL),
    (26103, 'sys_security_action', '全站限时封禁来源 IP', 'BLOCK', 'error', 3, NULL),
    (26104, 'sys_security_action', '暂停验证', 'COOLDOWN', 'warning', 4, NULL),
    (26105, 'sys_security_action', '增强人机验证', 'CHALLENGE', 'warning', 5, NULL),
    (26110, 'sys_security_restriction_status', '风控中', 'ACTIVE', 'warning', 0, NULL),
    (26111, 'sys_security_restriction_status', '已结束', 'ENDED', 'default', 1, NULL),
    (26112, 'sys_security_restriction_status', '已提前解封', 'RELEASED', 'default', 2, NULL),
    (26113, 'sys_security_restriction_status', '已失效', 'INACTIVE', 'default', 3, NULL),
    (26114, 'sys_security_restriction_status', '仅记录', 'NONE', 'default', 4, NULL),
    (26115, 'sys_security_restriction_status', '状态未知', 'UNKNOWN', 'default', 5, NULL),
    (26120, 'sys_security_ban_status', '生效中', 'ACTIVE', 'warning', 0, NULL),
    (26121, 'sys_security_ban_status', '已解封', 'RELEASED', 'default', 1, NULL),
    (26122, 'sys_security_ban_status', '已到期', 'EXPIRED', 'default', 2, NULL),
    (26130, 'sys_security_ban_source', '自动策略', 'AUTO', 'info', 0, NULL),
    (26131, 'sys_security_ban_source', '人工封禁', 'MANUAL', 'default', 1, NULL),
    (26140, 'sys_security_ban_duration', '限时封禁', 'false', 'default', 0, NULL),
    (26141, 'sys_security_ban_duration', '永久封禁', 'true', 'warning', 1, NULL),
    (26200, 'sys_captcha_type', '滑块拼图', 'SLIDER', 'info', 0, NULL),
    (26201, 'sys_captcha_type', '旋转对齐', 'ROTATE', 'info', 1, NULL),
    (26202, 'sys_captcha_type', '滑动还原', 'CONCAT', 'info', 2, NULL),
    (26203, 'sys_captcha_type', '文字点选', 'WORD_CLICK', 'info', 3, NULL),
    (26204, 'sys_captcha_type', '图标点选', 'ICON_CLICK', 'info', 4, NULL);

INSERT INTO plugin_app_package_platform (id, platform, create_by, create_time)
VALUES (1, 'HARMONY', 0, CURRENT_TIMESTAMP), (2, 'IOS', 0, CURRENT_TIMESTAMP),
       (3, 'ANDROID', 0, CURRENT_TIMESTAMP), (4, 'WINDOWS', 0, CURRENT_TIMESTAMP);

COMMIT;
