-- MySQL 8.0.29+ including 8.4. For older versions see 004_sku_codes.md.
-- Run during a maintenance window. Stop on the first error. Never ignore duplicated codes.
INSERT INTO jsh_sku_barcode(tenant_id,code,extend_id,is_alias)
SELECT m.tenant_id,trim(m.bar_code),m.id,0 FROM jsh_material_extend m
WHERE m.tenant_id IS NOT NULL AND COALESCE(m.delete_flag,'0')='0' AND trim(m.bar_code)<>''
AND NOT EXISTS (SELECT 1 FROM jsh_sku_barcode r WHERE r.tenant_id=m.tenant_id AND r.extend_id=m.id
 AND r.code=trim(m.bar_code) AND r.is_alias=0);

DELIMITER $$
CREATE TRIGGER IF NOT EXISTS mjerp_code_insert AFTER INSERT ON jsh_material_extend FOR EACH ROW
BEGIN
 IF NEW.tenant_id IS NOT NULL AND COALESCE(NEW.delete_flag,'0')='0' AND trim(NEW.bar_code)<>'' THEN
  INSERT INTO jsh_sku_barcode VALUES(NEW.tenant_id,trim(NEW.bar_code),NEW.id,0);
 END IF;
END$$
CREATE TRIGGER IF NOT EXISTS mjerp_code_update AFTER UPDATE ON jsh_material_extend FOR EACH ROW
BEGIN
 IF NOT (OLD.bar_code <=> NEW.bar_code) OR NOT (OLD.delete_flag <=> NEW.delete_flag) OR NOT (OLD.tenant_id <=> NEW.tenant_id) THEN
  DELETE FROM jsh_sku_barcode WHERE tenant_id=OLD.tenant_id AND extend_id=OLD.id AND
    (is_alias=0 OR NEW.delete_flag='1' OR NOT (OLD.tenant_id <=> NEW.tenant_id));
  IF NEW.tenant_id IS NOT NULL AND COALESCE(NEW.delete_flag,'0')='0' AND trim(NEW.bar_code)<>'' THEN
   INSERT INTO jsh_sku_barcode VALUES(NEW.tenant_id,trim(NEW.bar_code),NEW.id,0);
  END IF;
 END IF;
END$$
CREATE TRIGGER IF NOT EXISTS mjerp_code_delete AFTER DELETE ON jsh_material_extend FOR EACH ROW
BEGIN
 DELETE FROM jsh_sku_barcode WHERE tenant_id=OLD.tenant_id AND extend_id=OLD.id;
END$$
DELIMITER ;
