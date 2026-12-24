-- REQ-001: store direct purchase receipt -> HQ accounting purchase-in -> automatic transfer.
-- Run after 001-006 on MySQL 8. No historical bill is rewritten.

SET @mj_sql = IF(EXISTS (SELECT 1 FROM information_schema.columns WHERE TABLE_SCHEMA=DATABASE()
 AND TABLE_NAME='jsh_depot_head' AND COLUMN_NAME='store_receipt_flag'), 'SELECT 1',
 'ALTER TABLE jsh_depot_head ADD COLUMN store_receipt_flag CHAR(1) NOT NULL DEFAULT ''0''');
PREPARE mj_stmt FROM @mj_sql;
EXECUTE mj_stmt;
DEALLOCATE PREPARE mj_stmt;

SET @mj_sql = IF(EXISTS (SELECT 1 FROM information_schema.columns WHERE TABLE_SCHEMA=DATABASE()
 AND TABLE_NAME='jsh_depot_head' AND COLUMN_NAME='source_header_id'), 'SELECT 1',
 'ALTER TABLE jsh_depot_head ADD COLUMN source_header_id BIGINT NULL');
PREPARE mj_stmt FROM @mj_sql;
EXECUTE mj_stmt;
DEALLOCATE PREPARE mj_stmt;

SET @mj_sql = IF(EXISTS (SELECT 1 FROM information_schema.columns WHERE TABLE_SCHEMA=DATABASE()
 AND TABLE_NAME='jsh_depot_item' AND COLUMN_NAME='receive_depot_id'), 'SELECT 1',
 'ALTER TABLE jsh_depot_item ADD COLUMN receive_depot_id BIGINT NULL');
PREPARE mj_stmt FROM @mj_sql;
EXECUTE mj_stmt;
DEALLOCATE PREPARE mj_stmt;

CREATE TABLE IF NOT EXISTS jsh_store_purchase_transfer (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    source_header_id BIGINT NOT NULL,
    source_number VARCHAR(50) NOT NULL,
    transfer_header_id BIGINT NULL,
    hq_depot_id BIGINT NOT NULL,
    receive_depot_id BIGINT NULL,
    store_id BIGINT NULL,
    total_amount DECIMAL(28,8) NOT NULL DEFAULT 0,
    status VARCHAR(16) NOT NULL,
    created_by BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_spt_source (tenant_id, source_header_id),
    UNIQUE KEY uq_spt_transfer (tenant_id, transfer_header_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS jsh_internal_transaction (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    source_header_id BIGINT NOT NULL,
    source_number VARCHAR(50) NOT NULL,
    transfer_header_id BIGINT NULL,
    event_type VARCHAR(32) NOT NULL,
    direction VARCHAR(24) NOT NULL,
    amount DECIMAL(28,8) NOT NULL,
    biz_time DATETIME NULL,
    status CHAR(1) NOT NULL DEFAULT '1',
    remark VARCHAR(255) NULL,
    created_by BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_it_source_direction (tenant_id, source_header_id, store_id, event_type, direction),
    KEY idx_it_store (tenant_id, store_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
