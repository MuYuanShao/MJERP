-- REQ-006. Apply once to the selected MJERP database. No legacy depot is assigned automatically.
CREATE TABLE IF NOT EXISTS jsh_store (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    code VARCHAR(32) NOT NULL,
    name VARCHAR(64) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, code),
    UNIQUE (tenant_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS jsh_store_depot (
    tenant_id BIGINT NOT NULL,
    depot_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    bound_by BIGINT NOT NULL,
    bound_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, depot_id),
    CONSTRAINT fk_store_depot_store FOREIGN KEY (tenant_id, store_id)
        REFERENCES jsh_store (tenant_id, id),
    CONSTRAINT fk_store_depot_depot FOREIGN KEY (depot_id)
        REFERENCES jsh_depot (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
