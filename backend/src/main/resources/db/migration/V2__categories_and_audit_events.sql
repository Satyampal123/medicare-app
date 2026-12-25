-- MySQL commits each DDL statement. A retry can encounter this table if
-- the following audit_events foreign key had to wait for a users lock.
CREATE TABLE IF NOT EXISTS categories (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) COLLATE utf8mb4_0900_as_ci NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_categories_name UNIQUE (name),
    CONSTRAINT chk_categories_name CHECK (CHAR_LENGTH(TRIM(name)) > 0 AND name = TRIM(name)),
    CONSTRAINT chk_categories_active CHECK (active IN (0, 1)),
    CONSTRAINT chk_categories_version CHECK (version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE audit_events (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_id BIGINT NULL,
    action VARCHAR(80) NOT NULL,
    target_type VARCHAR(40) NOT NULL,
    target_id BIGINT NULL,
    outcome VARCHAR(32) NOT NULL,
    correlation_id VARCHAR(64) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_audit_actor FOREIGN KEY (actor_id) REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_audit_fields CHECK (
        CHAR_LENGTH(TRIM(action)) > 0 AND CHAR_LENGTH(TRIM(target_type)) > 0
        AND CHAR_LENGTH(TRIM(outcome)) > 0 AND CHAR_LENGTH(TRIM(correlation_id)) > 0
    ),
    INDEX ix_audit_actor_time (actor_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
