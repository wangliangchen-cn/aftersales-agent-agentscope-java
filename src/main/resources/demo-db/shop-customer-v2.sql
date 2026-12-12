-- 将早期 B2B SaaS 租户/角色模型改为普通商城买家，保留用户 ID 和全部交易。
ALTER TABLE demo_transaction DROP CONSTRAINT IF EXISTS fk_demo_tenant_customer;
DROP INDEX IF EXISTS idx_demo_transaction_customer;
DROP INDEX IF EXISTS idx_demo_customer_tenant;
ALTER TABLE demo_transaction DROP COLUMN IF EXISTS tenant_id;
ALTER TABLE demo_customer DROP CONSTRAINT IF EXISTS uq_demo_tenant_customer;
ALTER TABLE demo_customer DROP COLUMN IF EXISTS tenant_id;
ALTER TABLE demo_customer DROP COLUMN IF EXISTS customer_role;
ALTER TABLE demo_transaction ADD CONSTRAINT fk_demo_customer
    FOREIGN KEY (customer_id) REFERENCES demo_customer(customer_id);
CREATE INDEX IF NOT EXISTS idx_demo_transaction_customer
    ON demo_transaction(customer_id, purchased_at);

-- 仅改写初始样本名称；用户自己修改过的名称保持原样。
UPDATE demo_customer SET display_name = CASE customer_id
    WHEN 'CUST-001' THEN '顾客一'
    WHEN 'CUST-002' THEN '顾客二'
    WHEN 'CUST-003' THEN '顾客三'
    WHEN 'CUST-004' THEN '顾客四'
    WHEN 'CUST-005' THEN '顾客五'
    WHEN 'CUST-006' THEN '顾客六'
    WHEN 'CUST-007' THEN '顾客七'
    WHEN 'CUST-008' THEN '顾客八'
    WHEN 'CUST-009' THEN '顾客九'
    WHEN 'CUST-010' THEN '顾客十'
    ELSE display_name END
WHERE display_name LIKE '客户%（%';
