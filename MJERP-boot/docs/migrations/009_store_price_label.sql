-- REQ-002/003/004 基础能力：门店差异化零售价、商品标签模板与打印历史
CREATE TABLE IF NOT EXISTS jsh_store_price (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  tenant_id BIGINT NOT NULL,
  store_id BIGINT NOT NULL,
  material_id BIGINT NOT NULL,
  sku VARCHAR(50) NOT NULL DEFAULT '',
  retail_unit VARCHAR(50) NOT NULL,
  price DECIMAL(24,6) NOT NULL,
  effective_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_by BIGINT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uq_mj_store_price (tenant_id, store_id, material_id, sku, retail_unit, effective_time),
  KEY idx_mj_store_price_lookup (tenant_id, store_id, material_id, sku)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='门店SKU零售价（按生效时间取最新）';

CREATE TABLE IF NOT EXISTS jsh_label_template (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  tenant_id BIGINT NOT NULL,
  code VARCHAR(40) NOT NULL,
  name VARCHAR(100) NOT NULL,
  width_mm DECIMAL(8,2) NOT NULL DEFAULT 30,
  height_mm DECIMAL(8,2) NOT NULL DEFAULT 20,
  fields VARCHAR(500) NOT NULL DEFAULT 'name,spec,unit,barcode,price,store',
  barcode_type VARCHAR(20) NOT NULL DEFAULT 'CODE128',
  published CHAR(1) NOT NULL DEFAULT '1',
  version INT NOT NULL DEFAULT 1,
  updated_by BIGINT NULL,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uq_mj_label_template (tenant_id, code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品标签模板';

CREATE TABLE IF NOT EXISTS jsh_label_print (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  tenant_id BIGINT NOT NULL,
  bill_id BIGINT NOT NULL,
  bill_number VARCHAR(50) NULL,
  store_id BIGINT NULL,
  item_id BIGINT NOT NULL,
  material_id BIGINT NOT NULL,
  sku VARCHAR(50) NOT NULL DEFAULT '',
  retail_unit VARCHAR(50) NULL,
  barcode VARCHAR(50) NULL,
  quantity DECIMAL(24,6) NOT NULL DEFAULT 0,
  label_count INT NOT NULL DEFAULT 0,
  price DECIMAL(24,6) NULL,
  price_source VARCHAR(10) NULL,
  template_code VARCHAR(40) NULL,
  template_version INT NOT NULL DEFAULT 0,
  operator_id BIGINT NULL,
  operator_name VARCHAR(50) NULL,
  printed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_mj_label_print_bill (tenant_id, bill_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品标签打印历史';

-- 菜单：商品管理 → 门店价格与标签（授权给租户角色和租户管理员角色）
INSERT INTO jsh_function (number, name, parent_number, url, component, state, sort, enabled, type, push_btn, icon, delete_flag)
SELECT '010106', '门店价格与标签', '0101', '/material/store_price', '/material/StorePriceList', b'1', '0290', b'1', '电脑版', NULL, 'tags', '0'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM jsh_function WHERE url='/material/store_price' AND delete_flag='0');

SET @store_price_fun_id = (SELECT id FROM jsh_function WHERE url='/material/store_price' AND delete_flag='0' ORDER BY id LIMIT 1);

UPDATE jsh_user_business
SET value = CONCAT(value, CONCAT('[', @store_price_fun_id, ']'))
WHERE type='RoleFunctions' AND delete_flag='0' AND tenant_id IS NULL AND key_id IN ('4','10')
  AND value NOT LIKE CONCAT('%[', @store_price_fun_id, ']%');
