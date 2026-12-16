package com.example.dms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DatabaseConstraintsAndIndexesTest {

    private static final long TENANT_ID = 888_101L;
    private static final long WAREHOUSE_ID = 888_102L;
    private static final long PRODUCT_ID = 888_103L;
    private static final long CUSTOMER_ID = 888_104L;
    private static final long ORDER_ID = 888_105L;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private void seedBaseRows() {
        jdbcTemplate.update(
            "insert into tenants(id, name, active, tenant_code) values (?, 'Constraint Tenant', true, 'const-tenant') on conflict do nothing",
            TENANT_ID
        );
        jdbcTemplate.update(
            "insert into warehouses(id, tenant_id, name) values (?, ?, 'Constraint WH') on conflict do nothing",
            WAREHOUSE_ID,
            TENANT_ID
        );
        jdbcTemplate.update(
            "insert into products(id, tenant_id, name, sku, cost_price, selling_price, min_stock, active) " +
                "values (?, ?, 'Constraint Product', 'PRD-CONST-1', 100, 150, 1, true) on conflict do nothing",
            PRODUCT_ID,
            TENANT_ID
        );
        jdbcTemplate.update(
            "insert into customers(id, tenant_id, name, credit_limit, payment_term_days, active) " +
                "values (?, ?, 'Constraint Cust', 1000, 30, true) on conflict do nothing",
            CUSTOMER_ID,
            TENANT_ID
        );
        jdbcTemplate.update(
            "insert into sales_orders(id, tenant_id, customer_id, warehouse_id, code, status, total_amount, paid_amount, debt_amount) " +
                "values (?, ?, ?, ?, 'SO-CONST-1', 'COMPLETED', 100, 0, 100) on conflict do nothing",
            ORDER_ID,
            TENANT_ID,
            CUSTOMER_ID,
            WAREHOUSE_ID
        );
    }

    @Test
    void databaseRejectsZeroPaymentAmount() {
        seedBaseRows();
        assertThatThrownBy(() -> jdbcTemplate.update(
            "insert into payments(tenant_id, customer_id, sales_order_id, code, amount, debt_before, debt_after, request_key, created_by) " +
                "values (?, ?, ?, 'PAY-ZERO-1', 0, 100, 100, 'req-zero-1', 1)",
            TENANT_ID,
            CUSTOMER_ID,
            ORDER_ID
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseRejectsNegativeStockQuantity() {
        seedBaseRows();
        assertThatThrownBy(() -> jdbcTemplate.update(
            "insert into stock_items(tenant_id, warehouse_id, product_id, quantity_on_hand, version) values (?, ?, ?, -1, 0)",
            TENANT_ID,
            WAREHOUSE_ID,
            PRODUCT_ID
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseRejectsSalesOrderForNonexistentCustomer() {
        seedBaseRows();
        assertThatThrownBy(() -> jdbcTemplate.update(
            "insert into sales_orders(tenant_id, customer_id, warehouse_id, code, status, total_amount, paid_amount, debt_amount) " +
                "values (?, ?, ?, 'SO-BAD-CUST', 'DRAFT', 100, 100, 0)",
            TENANT_ID,
            999_999_999L,
            WAREHOUSE_ID
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void auditAndNotificationQueriesCanUseCompositeIndexes() {
        jdbcTemplate.execute("SET LOCAL enable_seqscan = off");

        List<String> auditPlan = jdbcTemplate.queryForList(
            "EXPLAIN SELECT id FROM audit_logs WHERE tenant_id = 1 ORDER BY created_at DESC, id DESC LIMIT 20",
            String.class
        );
        List<String> notificationPlan = jdbcTemplate.queryForList(
            "EXPLAIN SELECT id FROM notifications WHERE tenant_id = 1 ORDER BY created_at DESC LIMIT 20",
            String.class
        );

        assertThat(String.join("\n", auditPlan)).contains("Index");
        assertThat(String.join("\n", notificationPlan)).contains("Index");
    }
}
