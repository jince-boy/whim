CREATE TABLE app_release (
    id BIGINT NOT NULL PRIMARY KEY,
    dept_id BIGINT,
    platform VARCHAR(15) NOT NULL,
    version_code INT NOT NULL,
    version_name VARCHAR(64) NOT NULL,
    minimum_version_code INT NOT NULL,
    release_notes VARCHAR(2000) NOT NULL,
    file_key CHAR(32) NOT NULL,
    file_name VARCHAR(200) NOT NULL,
    file_size BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL,
    revision INT NOT NULL DEFAULT 0,
    published_at DATETIME,
    create_by BIGINT NOT NULL,
    create_time DATETIME NOT NULL,
    update_by BIGINT,
    update_time DATETIME,
    delete_by BIGINT,
    delete_time DATETIME,
    deleted BIGINT NOT NULL DEFAULT 0,
    UNIQUE (platform, version_code, deleted)
);

CREATE INDEX idx_app_release_current ON app_release (platform, status, deleted, version_code);

CREATE TABLE release_platform (
    id BIGINT NOT NULL PRIMARY KEY,
    platform VARCHAR(15) NOT NULL UNIQUE,
    published_limit INT NOT NULL DEFAULT 0,
    create_by BIGINT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by BIGINT,
    update_time DATETIME,
    delete_by BIGINT,
    delete_time DATETIME,
    deleted BIGINT NOT NULL DEFAULT 0
);

INSERT INTO release_platform (id, platform) VALUES
    (1, 'ANDROID'), (2, 'HARMONY'), (3, 'IOS'), (4, 'WINDOWS');
