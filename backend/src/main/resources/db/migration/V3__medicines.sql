CREATE TABLE medicines (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    category_id BIGINT NOT NULL,
    sku VARCHAR(64) COLLATE utf8mb4_0900_as_ci NOT NULL,
    name VARCHAR(160) NOT NULL,
    manufacturer VARCHAR(160) NOT NULL,
    pack VARCHAR(100) NOT NULL,
    description TEXT NOT NULL,
    image_key VARCHAR(255) NULL,
    price DECIMAL(12,2) NOT NULL,
    stock INT NOT NULL DEFAULT 0,
    requires_prescription BOOLEAN NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_medicines_category FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE RESTRICT,
    CONSTRAINT uk_medicines_sku UNIQUE (sku),
    CONSTRAINT chk_medicines_sku CHECK (CHAR_LENGTH(TRIM(sku)) > 0 AND sku = TRIM(sku)),
    CONSTRAINT chk_medicines_fields CHECK (
        CHAR_LENGTH(TRIM(name)) > 0 AND CHAR_LENGTH(TRIM(manufacturer)) > 0
        AND CHAR_LENGTH(TRIM(pack)) > 0 AND CHAR_LENGTH(TRIM(description)) > 0
    ),
    CONSTRAINT chk_medicines_price CHECK (price > 0),
    CONSTRAINT chk_medicines_stock CHECK (stock >= 0),
    CONSTRAINT chk_medicines_flags CHECK (requires_prescription IN (0, 1) AND active IN (0, 1)),
    CONSTRAINT chk_medicines_version CHECK (version >= 0),
    INDEX ix_medicines_category (category_id, active, name, id),
    INDEX ix_medicines_stock (active, stock)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
