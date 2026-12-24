-- MySQL 8. Run 001-003 first. No historical bill or barcode is renumbered.
CREATE TABLE IF NOT EXISTS jsh_code_rule (
 tenant_id BIGINT NOT NULL, kind VARCHAR(16) NOT NULL, prefix VARCHAR(12) NOT NULL,
 period_kind VARCHAR(10) NOT NULL, width_num INT NOT NULL, date_format_key VARCHAR(10) NOT NULL,
 PRIMARY KEY(tenant_id,kind)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS jsh_code_counter (
 tenant_id BIGINT NOT NULL, kind VARCHAR(16) NOT NULL, period_key VARCHAR(16) NOT NULL,
 current_seq BIGINT NOT NULL, PRIMARY KEY(tenant_id,kind,period_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS jsh_code_issue (
 tenant_id BIGINT NOT NULL, kind VARCHAR(16) NOT NULL, code VARCHAR(50) NOT NULL,
 issued_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(tenant_id,kind,code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS jsh_master_code (
 tenant_id BIGINT NOT NULL, kind VARCHAR(16) NOT NULL, object_id BIGINT NOT NULL, code VARCHAR(50) NOT NULL,
 PRIMARY KEY(tenant_id,kind,object_id), UNIQUE(tenant_id,kind,code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS jsh_sku_usage (
 tenant_id BIGINT NOT NULL, material_id BIGINT NOT NULL, sku VARCHAR(50) NOT NULL,
 purchase_id BIGINT NOT NULL, retail_id BIGINT NOT NULL, count_id BIGINT NOT NULL,
 PRIMARY KEY(tenant_id,material_id,sku)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS jsh_sku_barcode (
 tenant_id BIGINT NOT NULL, code VARCHAR(50) NOT NULL, extend_id BIGINT NOT NULL, is_alias BOOLEAN NOT NULL,
 PRIMARY KEY(tenant_id,code), INDEX idx_owner(tenant_id,extend_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
