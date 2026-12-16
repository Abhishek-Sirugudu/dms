CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX IF NOT EXISTS idx_audit_logs_tenant_created_id
    ON audit_logs (tenant_id, created_at DESC, id DESC);

CREATE INDEX IF NOT EXISTS idx_notifications_tenant_created
    ON notifications (tenant_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_inventory_tx_tenant_created_id
    ON inventory_transactions (tenant_id, created_at DESC, id DESC);

CREATE INDEX IF NOT EXISTS idx_sales_orders_tenant_customer_created
    ON sales_orders (tenant_id, customer_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_app_users_tenant
    ON app_users (tenant_id);

CREATE INDEX IF NOT EXISTS idx_customers_name_trgm
    ON customers USING gin (LOWER(name) gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_products_name_trgm
    ON products USING gin (LOWER(name) gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_products_sku_trgm
    ON products USING gin (LOWER(sku) gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_sales_orders_code_trgm
    ON sales_orders USING gin (LOWER(code) gin_trgm_ops);
