CREATE TABLE software_app (
    id BIGINT NOT NULL PRIMARY KEY,
    app_code VARCHAR(32) NOT NULL UNIQUE,
    name VARCHAR(60) NOT NULL,
    revision INT NOT NULL DEFAULT 0,
    create_by BIGINT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by BIGINT,
    update_time DATETIME,
    delete_by BIGINT,
    delete_time DATETIME,
    deleted BIGINT NOT NULL DEFAULT 0
);
INSERT INTO software_app (id, app_code, name) VALUES (1, 'default', '默认应用');

ALTER TABLE app_release ADD COLUMN external_url VARCHAR(1024) NOT NULL DEFAULT '';
ALTER TABLE app_release ADD COLUMN rollout INT NOT NULL DEFAULT 100;
ALTER TABLE app_release ADD COLUMN download_count BIGINT NOT NULL DEFAULT 0;

ALTER TABLE release_platform ADD COLUMN app_code VARCHAR(32) NOT NULL DEFAULT 'default';
ALTER TABLE release_platform ADD COLUMN client_platform VARCHAR(15);
ALTER TABLE release_platform ADD COLUMN channel VARCHAR(10) NOT NULL DEFAULT 'stable';
CREATE INDEX idx_platform_app ON release_platform (app_code, channel, client_platform);

INSERT INTO release_platform (id, platform, client_platform, channel) VALUES
    (5, 'MACOS', 'MACOS', 'stable'), (6, 'LINUX', 'LINUX', 'stable'),
    (7, 'ANDROID_BETA', 'ANDROID', 'beta'), (8, 'IOS_BETA', 'IOS', 'beta'),
    (9, 'HARMONY_BETA', 'HARMONY', 'beta'), (10, 'WINDOWS_BETA', 'WINDOWS', 'beta'),
    (11, 'MACOS_BETA', 'MACOS', 'beta'), (12, 'LINUX_BETA', 'LINUX', 'beta');
