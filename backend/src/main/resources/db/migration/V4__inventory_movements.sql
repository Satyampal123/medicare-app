-- Order-linked movement types and references belong to the order migration.
CREATE TABLE inventory_movements (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    medicine_id BIGINT NOT NULL,
    actor_id BIGINT NOT NULL,
    kind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    delta INT NOT NULL,
    balance INT NOT NULL,
    reason VARCHAR(300) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_movements_medicine FOREIGN KEY (medicine_id) REFERENCES medicines(id) ON DELETE RESTRICT,
    CONSTRAINT fk_movements_actor FOREIGN KEY (actor_id) REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_movements_kind CHECK (kind = 'ADJUSTMENT'),
    CONSTRAINT chk_movements_delta CHECK (delta <> 0),
    CONSTRAINT chk_movements_balance CHECK (balance >= 0),
    CONSTRAINT chk_movements_reason CHECK (CHAR_LENGTH(TRIM(reason)) > 0),
    INDEX ix_movements_medicine_time (medicine_id, created_at, id),
    INDEX ix_movements_actor (actor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
