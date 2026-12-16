-- Pre-check data integrity before enforcing NOT NULL and CHECK constraints.
DO $$
DECLARE
    bad_count BIGINT;
BEGIN
    SELECT COUNT(*) INTO bad_count FROM stock_items WHERE quantity_on_hand IS NULL OR quantity_on_hand < 0;
    IF bad_count > 0 THEN
        RAISE EXCEPTION 'Migration V19 aborted: % stock_items rows have NULL or negative quantity_on_hand', bad_count;
    END IF;

    SELECT COUNT(*) INTO bad_count FROM payments WHERE amount IS NULL OR amount <= 0;
    IF bad_count > 0 THEN
        RAISE EXCEPTION 'Migration V19 aborted: % payments rows have NULL or non-positive amount', bad_count;
    END IF;

    SELECT COUNT(*) INTO bad_count FROM customer_debt_transactions WHERE amount IS NULL OR amount <= 0 OR remaining_amount IS NULL OR remaining_amount < 0;
    IF bad_count > 0 THEN
        RAISE EXCEPTION 'Migration V19 aborted: % customer_debt_transactions rows violate amount/remaining_amount bounds', bad_count;
    END IF;

    SELECT COUNT(*) INTO bad_count FROM sales_order_items WHERE quantity IS NULL OR quantity <= 0 OR unit_price IS NULL OR unit_price < 0 OR discount_amount IS NULL OR discount_amount < 0 OR line_total IS NULL OR line_total < 0;
    IF bad_count > 0 THEN
        RAISE EXCEPTION 'Migration V19 aborted: % sales_order_items rows violate quantity/price bounds', bad_count;
    END IF;
END $$;

-- NOT NULL constraints
ALTER TABLE tenants
    ALTER COLUMN name SET NOT NULL,
    ALTER COLUMN active SET NOT NULL;

ALTER TABLE app_users
    ALTER COLUMN username SET NOT NULL,
    ALTER COLUMN password_hash SET NOT NULL,
    ALTER COLUMN tenant_id SET NOT NULL,
    ALTER COLUMN active SET NOT NULL;

ALTER TABLE products
    ALTER COLUMN tenant_id SET NOT NULL,
    ALTER COLUMN name SET NOT NULL,
    ALTER COLUMN cost_price SET NOT NULL,
    ALTER COLUMN selling_price SET NOT NULL,
    ALTER COLUMN min_stock SET NOT NULL,
    ALTER COLUMN active SET NOT NULL;

ALTER TABLE customers
    ALTER COLUMN tenant_id SET NOT NULL,
    ALTER COLUMN name SET NOT NULL,
    ALTER COLUMN credit_limit SET NOT NULL,
    ALTER COLUMN payment_term_days SET NOT NULL,
    ALTER COLUMN active SET NOT NULL;

ALTER TABLE warehouses
    ALTER COLUMN tenant_id SET NOT NULL,
    ALTER COLUMN name SET NOT NULL;

ALTER TABLE stock_items
    ALTER COLUMN tenant_id SET NOT NULL,
    ALTER COLUMN warehouse_id SET NOT NULL,
    ALTER COLUMN product_id SET NOT NULL,
    ALTER COLUMN quantity_on_hand SET NOT NULL;

ALTER TABLE inventory_transactions
    ALTER COLUMN tenant_id SET NOT NULL,
    ALTER COLUMN warehouse_id SET NOT NULL,
    ALTER COLUMN product_id SET NOT NULL,
    ALTER COLUMN direction SET NOT NULL,
    ALTER COLUMN quantity SET NOT NULL,
    ALTER COLUMN before_quantity SET NOT NULL,
    ALTER COLUMN after_quantity SET NOT NULL;

ALTER TABLE sales_orders
    ALTER COLUMN tenant_id SET NOT NULL,
    ALTER COLUMN customer_id SET NOT NULL,
    ALTER COLUMN warehouse_id SET NOT NULL,
    ALTER COLUMN code SET NOT NULL,
    ALTER COLUMN status SET NOT NULL,
    ALTER COLUMN total_amount SET NOT NULL,
    ALTER COLUMN paid_amount SET NOT NULL,
    ALTER COLUMN debt_amount SET NOT NULL;

ALTER TABLE sales_order_items
    ALTER COLUMN sales_order_id SET NOT NULL,
    ALTER COLUMN product_id SET NOT NULL,
    ALTER COLUMN quantity SET NOT NULL,
    ALTER COLUMN unit_price SET NOT NULL,
    ALTER COLUMN discount_amount SET NOT NULL,
    ALTER COLUMN line_total SET NOT NULL;

ALTER TABLE customer_debt_transactions
    ALTER COLUMN tenant_id SET NOT NULL,
    ALTER COLUMN customer_id SET NOT NULL,
    ALTER COLUMN direction SET NOT NULL,
    ALTER COLUMN amount SET NOT NULL,
    ALTER COLUMN remaining_amount SET NOT NULL;

ALTER TABLE payments
    ALTER COLUMN tenant_id SET NOT NULL,
    ALTER COLUMN customer_id SET NOT NULL,
    ALTER COLUMN amount SET NOT NULL;

ALTER TABLE invoices
    ALTER COLUMN tenant_id SET NOT NULL,
    ALTER COLUMN customer_id SET NOT NULL,
    ALTER COLUMN invoice_number SET NOT NULL,
    ALTER COLUMN status SET NOT NULL,
    ALTER COLUMN total_amount SET NOT NULL;

ALTER TABLE invoice_items
    ALTER COLUMN tenant_id SET NOT NULL,
    ALTER COLUMN invoice_id SET NOT NULL,
    ALTER COLUMN product_id SET NOT NULL,
    ALTER COLUMN quantity SET NOT NULL,
    ALTER COLUMN unit_price SET NOT NULL,
    ALTER COLUMN line_total SET NOT NULL;

ALTER TABLE audit_logs
    ALTER COLUMN tenant_id SET NOT NULL,
    ALTER COLUMN action SET NOT NULL;

ALTER TABLE notifications
    ALTER COLUMN tenant_id SET NOT NULL,
    ALTER COLUMN type SET NOT NULL,
    ALTER COLUMN title SET NOT NULL,
    ALTER COLUMN message SET NOT NULL;

-- CHECK constraints
ALTER TABLE stock_items
    ADD CONSTRAINT chk_stock_items_qty_non_negative CHECK (quantity_on_hand >= 0);

ALTER TABLE payments
    ADD CONSTRAINT chk_payments_amount_positive CHECK (amount > 0);

ALTER TABLE customer_debt_transactions
    ADD CONSTRAINT chk_debt_tx_amount_positive CHECK (amount > 0),
    ADD CONSTRAINT chk_debt_tx_remaining_non_negative CHECK (remaining_amount >= 0);

ALTER TABLE sales_order_items
    ADD CONSTRAINT chk_sales_order_items_qty_positive CHECK (quantity > 0),
    ADD CONSTRAINT chk_sales_order_items_price_non_negative CHECK (unit_price >= 0),
    ADD CONSTRAINT chk_sales_order_items_discount_non_negative CHECK (discount_amount >= 0),
    ADD CONSTRAINT chk_sales_order_items_line_total_non_negative CHECK (line_total >= 0);

ALTER TABLE products
    ADD CONSTRAINT chk_products_bounds_non_negative CHECK (cost_price >= 0 AND selling_price >= 0 AND min_stock >= 0);

ALTER TABLE customers
    ADD CONSTRAINT chk_customers_bounds_non_negative CHECK (credit_limit >= 0 AND payment_term_days >= 0);

ALTER TABLE sales_orders
    ADD CONSTRAINT chk_sales_orders_amounts_non_negative CHECK (total_amount >= 0 AND paid_amount >= 0 AND debt_amount >= 0);

ALTER TABLE invoice_items
    ADD CONSTRAINT chk_invoice_items_bounds CHECK (quantity > 0 AND unit_price >= 0 AND COALESCE(discount_amount, 0) >= 0 AND line_total >= 0);

-- Foreign keys added as NOT VALID then validated
ALTER TABLE app_users ADD CONSTRAINT fk_app_users_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE app_users VALIDATE CONSTRAINT fk_app_users_tenant;

ALTER TABLE roles ADD CONSTRAINT fk_roles_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE roles VALIDATE CONSTRAINT fk_roles_tenant;

ALTER TABLE products ADD CONSTRAINT fk_products_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE products VALIDATE CONSTRAINT fk_products_tenant;

ALTER TABLE customers ADD CONSTRAINT fk_customers_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE customers VALIDATE CONSTRAINT fk_customers_tenant;

ALTER TABLE warehouses ADD CONSTRAINT fk_warehouses_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE warehouses VALIDATE CONSTRAINT fk_warehouses_tenant;

ALTER TABLE stock_items ADD CONSTRAINT fk_stock_items_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE stock_items VALIDATE CONSTRAINT fk_stock_items_tenant;
ALTER TABLE stock_items ADD CONSTRAINT fk_stock_items_warehouse FOREIGN KEY (warehouse_id) REFERENCES warehouses(id) NOT VALID;
ALTER TABLE stock_items VALIDATE CONSTRAINT fk_stock_items_warehouse;
ALTER TABLE stock_items ADD CONSTRAINT fk_stock_items_product FOREIGN KEY (product_id) REFERENCES products(id) NOT VALID;
ALTER TABLE stock_items VALIDATE CONSTRAINT fk_stock_items_product;

ALTER TABLE inventory_transactions ADD CONSTRAINT fk_inventory_tx_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE inventory_transactions VALIDATE CONSTRAINT fk_inventory_tx_tenant;
ALTER TABLE inventory_transactions ADD CONSTRAINT fk_inventory_tx_warehouse FOREIGN KEY (warehouse_id) REFERENCES warehouses(id) NOT VALID;
ALTER TABLE inventory_transactions VALIDATE CONSTRAINT fk_inventory_tx_warehouse;
ALTER TABLE inventory_transactions ADD CONSTRAINT fk_inventory_tx_product FOREIGN KEY (product_id) REFERENCES products(id) NOT VALID;
ALTER TABLE inventory_transactions VALIDATE CONSTRAINT fk_inventory_tx_product;

ALTER TABLE sales_orders ADD CONSTRAINT fk_sales_orders_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE sales_orders VALIDATE CONSTRAINT fk_sales_orders_tenant;
ALTER TABLE sales_orders ADD CONSTRAINT fk_sales_orders_customer FOREIGN KEY (customer_id) REFERENCES customers(id) NOT VALID;
ALTER TABLE sales_orders VALIDATE CONSTRAINT fk_sales_orders_customer;
ALTER TABLE sales_orders ADD CONSTRAINT fk_sales_orders_warehouse FOREIGN KEY (warehouse_id) REFERENCES warehouses(id) NOT VALID;
ALTER TABLE sales_orders VALIDATE CONSTRAINT fk_sales_orders_warehouse;

ALTER TABLE sales_order_items ADD CONSTRAINT fk_sales_order_items_product FOREIGN KEY (product_id) REFERENCES products(id) NOT VALID;
ALTER TABLE sales_order_items VALIDATE CONSTRAINT fk_sales_order_items_product;

ALTER TABLE customer_debt_transactions ADD CONSTRAINT fk_debt_tx_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE customer_debt_transactions VALIDATE CONSTRAINT fk_debt_tx_tenant;
ALTER TABLE customer_debt_transactions ADD CONSTRAINT fk_debt_tx_customer FOREIGN KEY (customer_id) REFERENCES customers(id) NOT VALID;
ALTER TABLE customer_debt_transactions VALIDATE CONSTRAINT fk_debt_tx_customer;

ALTER TABLE payments ADD CONSTRAINT fk_payments_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE payments VALIDATE CONSTRAINT fk_payments_tenant;
ALTER TABLE payments ADD CONSTRAINT fk_payments_customer FOREIGN KEY (customer_id) REFERENCES customers(id) NOT VALID;
ALTER TABLE payments VALIDATE CONSTRAINT fk_payments_customer;
ALTER TABLE payments ADD CONSTRAINT fk_payments_sales_order FOREIGN KEY (sales_order_id) REFERENCES sales_orders(id) NOT VALID;
ALTER TABLE payments VALIDATE CONSTRAINT fk_payments_sales_order;

ALTER TABLE invoices ADD CONSTRAINT fk_invoices_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE invoices VALIDATE CONSTRAINT fk_invoices_tenant;
ALTER TABLE invoices ADD CONSTRAINT fk_invoices_customer FOREIGN KEY (customer_id) REFERENCES customers(id) NOT VALID;
ALTER TABLE invoices VALIDATE CONSTRAINT fk_invoices_customer;
ALTER TABLE invoices ADD CONSTRAINT fk_invoices_sales_order FOREIGN KEY (sales_order_id) REFERENCES sales_orders(id) NOT VALID;
ALTER TABLE invoices VALIDATE CONSTRAINT fk_invoices_sales_order;

ALTER TABLE invoice_items ADD CONSTRAINT fk_invoice_items_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE invoice_items VALIDATE CONSTRAINT fk_invoice_items_tenant;
ALTER TABLE invoice_items ADD CONSTRAINT fk_invoice_items_product FOREIGN KEY (product_id) REFERENCES products(id) NOT VALID;
ALTER TABLE invoice_items VALIDATE CONSTRAINT fk_invoice_items_product;

ALTER TABLE audit_logs ADD CONSTRAINT fk_audit_logs_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE audit_logs VALIDATE CONSTRAINT fk_audit_logs_tenant;

ALTER TABLE notifications ADD CONSTRAINT fk_notifications_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE notifications VALIDATE CONSTRAINT fk_notifications_tenant;

ALTER TABLE notification_reads ADD CONSTRAINT fk_notification_reads_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE notification_reads VALIDATE CONSTRAINT fk_notification_reads_tenant;
ALTER TABLE notification_reads ADD CONSTRAINT fk_notification_reads_user FOREIGN KEY (user_id) REFERENCES app_users(id) NOT VALID;
ALTER TABLE notification_reads VALIDATE CONSTRAINT fk_notification_reads_user;

ALTER TABLE help_interactions ADD CONSTRAINT fk_help_interactions_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE help_interactions VALIDATE CONSTRAINT fk_help_interactions_tenant;

ALTER TABLE refresh_tokens ADD CONSTRAINT fk_refresh_tokens_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) NOT VALID;
ALTER TABLE refresh_tokens VALIDATE CONSTRAINT fk_refresh_tokens_tenant;
ALTER TABLE refresh_tokens ADD CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES app_users(id) NOT VALID;
ALTER TABLE refresh_tokens VALIDATE CONSTRAINT fk_refresh_tokens_user;
