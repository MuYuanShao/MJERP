-- Run after 001_store_depot.sql. The tenant is the headquarters root.
CREATE TABLE IF NOT EXISTS jsh_store_region (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    code VARCHAR(32) NOT NULL,
    name VARCHAR(64) NOT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, code),
    UNIQUE (tenant_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- No row means the legacy store reports directly to headquarters.
CREATE TABLE IF NOT EXISTS jsh_store_region_link (
    tenant_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    region_id BIGINT NULL,
    updated_by BIGINT NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, store_id),
    FOREIGN KEY (tenant_id, store_id) REFERENCES jsh_store (tenant_id, id),
    FOREIGN KEY (tenant_id, region_id) REFERENCES jsh_store_region (tenant_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 1 reserves the unique accounting slot. NULL permits multiple physical depots.
CREATE TABLE IF NOT EXISTS jsh_hq_depot (
    tenant_id BIGINT NOT NULL,
    depot_id BIGINT NOT NULL,
    accounting_slot TINYINT NULL,
    bound_by BIGINT NOT NULL,
    bound_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, depot_id),
    UNIQUE (tenant_id, accounting_slot),
    CHECK (accounting_slot IS NULL OR accounting_slot = 1),
    FOREIGN KEY (depot_id) REFERENCES jsh_depot (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
