CREATE TABLE device_item (
    id BIGINT NOT NULL PRIMARY KEY,
    dept_id BIGINT NOT NULL,
    asset_code VARCHAR(64) NOT NULL,
    name VARCHAR(100) NOT NULL,
    borrowed TINYINT NOT NULL DEFAULT 0,
    create_by BIGINT NOT NULL,
    create_time DATETIME NOT NULL,
    update_by BIGINT,
    update_time DATETIME,
    delete_by BIGINT,
    delete_time DATETIME,
    deleted BIGINT NOT NULL DEFAULT 0,
    UNIQUE (asset_code, deleted)
);

CREATE TABLE device_loan (
    id BIGINT NOT NULL PRIMARY KEY,
    dept_id BIGINT NOT NULL,
    device_id BIGINT NOT NULL,
    borrower_id BIGINT NOT NULL,
    create_by BIGINT NOT NULL,
    create_time DATETIME NOT NULL,
    update_by BIGINT,
    update_time DATETIME,
    delete_by BIGINT,
    delete_time DATETIME,
    deleted BIGINT NOT NULL DEFAULT 0,
    FOREIGN KEY (device_id) REFERENCES device_item(id)
);
