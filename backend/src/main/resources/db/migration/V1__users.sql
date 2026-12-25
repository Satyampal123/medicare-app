CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    email VARCHAR(254) COLLATE utf8mb4_bin NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(32) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT valid_role CHECK (role IN ('CUSTOMER', 'ADMIN')),
    CONSTRAINT normalized_email CHECK (email = LOWER(TRIM(email))),
    CONSTRAINT valid_active CHECK (active IN (0,1)),
    INDEX users_directory (role, active, name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
