-- REQ-001 / REQ-013:
-- 1) tenant level switch for the new store direct-purchase flow (default off)
-- 2) per-store (all bound warehouses share cost) + per-SKU moving weighted average cost table
-- Run after 001-007 on MySQL 8. Idempotent. No historical bill is rewritten.

SET @mj_sql = IF(EXISTS (SELECT 1 FROM information_schema.columns WHERE TABLE_SCHEMA=DATABASE()
 AND TABLE_NAME='jsh_system_config' AND COLUMN_NAME='store_purchase_flag'), 'SELECT 1',
 'ALTER TABLE jsh_system_config ADD COLUMN store_purchase_flag VARCHAR(1) NOT NULL DEFAULT ''0'' COMMENT ''门店直收采购新流程开关，0关闭，1启用''');
PREPARE mj_stmt FROM @mj_sql;
EXECUTE mj_stmt;
DEALLOCATE PREPARE mj_stmt;

CREATE TABLE IF NOT EXISTS jsh_store_sku_cost (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    cost_scope VARCHAR(32) NOT NULL COMMENT 'S:<store_id> 门店共享成本桶；D:<depot_id> 未绑定门店的独立仓库桶',
    material_id BIGINT NOT NULL,
    sku VARCHAR(100) NOT NULL DEFAULT '',
    quantity DECIMAL(24,6) NOT NULL DEFAULT 0,
    amount DECIMAL(24,8) NOT NULL DEFAULT 0,
    unit_price DECIMAL(24,8) NOT NULL DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uq_mj_store_sku_cost (tenant_id, cost_scope, material_id, sku),
    KEY idx_mj_store_sku_cost_material (tenant_id, material_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='门店+SKU移动加权平均成本';
