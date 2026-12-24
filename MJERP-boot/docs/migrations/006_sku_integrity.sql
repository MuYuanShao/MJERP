-- MySQL 8. Verify existing keys first. Do not remove or rewrite duplicates automatically.
SET @mj_sql = IF(EXISTS (SELECT 1 FROM information_schema.columns WHERE TABLE_SCHEMA=DATABASE()
 AND TABLE_NAME='jsh_depot_item' AND COLUMN_NAME='pack_ratio'), 'SELECT 1',
 'ALTER TABLE jsh_depot_item ADD COLUMN pack_ratio DECIMAL(30,8) NULL');
PREPARE mj_stmt FROM @mj_sql;
EXECUTE mj_stmt;
DEALLOCATE PREPARE mj_stmt;

SET @mj_sql = IF(EXISTS (SELECT 1 FROM information_schema.statistics WHERE TABLE_SCHEMA=DATABASE()
 AND TABLE_NAME='jsh_depot_head' AND INDEX_NAME='uq_mj_bill'), 'SELECT 1',
 'ALTER TABLE jsh_depot_head ADD UNIQUE INDEX uq_mj_bill (tenant_id, (CASE WHEN COALESCE(delete_flag,''0'')=''0'' THEN NULLIF(TRIM(number),'''') END))');
PREPARE mj_stmt FROM @mj_sql;
EXECUTE mj_stmt;
DEALLOCATE PREPARE mj_stmt;

SET @mj_sql = IF(EXISTS (SELECT 1 FROM information_schema.statistics WHERE TABLE_SCHEMA=DATABASE()
 AND TABLE_NAME='jsh_account_head' AND INDEX_NAME='uq_mj_financial'), 'SELECT 1',
 'ALTER TABLE jsh_account_head ADD UNIQUE INDEX uq_mj_financial (tenant_id, (CASE WHEN COALESCE(delete_flag,''0'')=''0'' THEN NULLIF(TRIM(bill_no),'''') END))');
PREPARE mj_stmt FROM @mj_sql;
EXECUTE mj_stmt;
DEALLOCATE PREPARE mj_stmt;

SET @mj_sql = IF(EXISTS (SELECT 1 FROM information_schema.statistics WHERE TABLE_SCHEMA=DATABASE()
 AND TABLE_NAME='jsh_material_extend' AND INDEX_NAME='uq_mj_variant_unit'), 'SELECT 1',
 'ALTER TABLE jsh_material_extend ADD UNIQUE INDEX uq_mj_variant_unit (tenant_id,material_id, (CASE WHEN COALESCE(delete_flag,''0'')=''0'' THEN NULLIF(TRIM(sku),'''') END),commodity_unit)');
PREPARE mj_stmt FROM @mj_sql;
EXECUTE mj_stmt;
DEALLOCATE PREPARE mj_stmt;
