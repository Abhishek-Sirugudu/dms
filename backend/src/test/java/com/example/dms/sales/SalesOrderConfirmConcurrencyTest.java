package com.example.dms.sales;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.dms.common.TenantContext;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class SalesOrderConfirmConcurrencyTest {

    private static final long TENANT_ID = 9_876_543_300L;
    private static final long WAREHOUSE_ID = 9_876_543_301L;
    private static final long CUSTOMER_ID = 9_876_543_302L;
    private static final long PRODUCT_A = 9_876_543_303L;
    private static final long PRODUCT_B = 9_876_543_304L;

    @Autowired
    private SalesOrderService salesOrderService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        cleanup();
        jdbcTemplate.update(
            "insert into tenants(id, name, tenant_code, active) values (?, 'Concurrency Tenant', 'conc-tenant', true) on conflict do nothing",
            TENANT_ID
        );
        jdbcTemplate.update("insert into warehouses(id, tenant_id, name) values (?, ?, 'Main') on conflict do nothing", WAREHOUSE_ID, TENANT_ID);
        jdbcTemplate.update(
            "insert into customers(id, tenant_id, name, credit_limit, payment_term_days, active) values (?, ?, 'Concurrent Customer', 0, 14, true) on conflict do nothing",
            CUSTOMER_ID,
            TENANT_ID
        );
        jdbcTemplate.update(
            "insert into products(id, tenant_id, name, sku, cost_price, selling_price, min_stock, active) values (?, ?, 'Prod A', 'PRD-CONC-A', 100, 150, 1, true) on conflict do nothing",
            PRODUCT_A,
            TENANT_ID
        );
        jdbcTemplate.update(
            "insert into products(id, tenant_id, name, sku, cost_price, selling_price, min_stock, active) values (?, ?, 'Prod B', 'PRD-CONC-B', 100, 150, 1, true) on conflict do nothing",
            PRODUCT_B,
            TENANT_ID
        );
        jdbcTemplate.update(
            "insert into stock_items(tenant_id, warehouse_id, product_id, quantity_on_hand, version) values (?, ?, ?, 20, 0)",
            TENANT_ID,
            WAREHOUSE_ID,
            PRODUCT_A
        );
        jdbcTemplate.update(
            "insert into stock_items(tenant_id, warehouse_id, product_id, quantity_on_hand, version) values (?, ?, ?, 20, 0)",
            TENANT_ID,
            WAREHOUSE_ID,
            PRODUCT_B
        );
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        cleanup();
    }

    @Test
    void concurrentConfirmWithOppositeLineOrdersDoesNotDeadlock() throws Exception {
        TenantContext.set(TENANT_ID, 1L);
        SalesOrderDetailResponse orderOne = salesOrderService.createOrder(new CreateSalesOrderRequest(
            CUSTOMER_ID,
            WAREHOUSE_ID,
            List.of(
                new SalesOrderItemRequest(PRODUCT_A, 3, BigDecimal.ZERO),
                new SalesOrderItemRequest(PRODUCT_B, 4, BigDecimal.ZERO)
            )
        ));
        SalesOrderDetailResponse orderTwo = salesOrderService.createOrder(new CreateSalesOrderRequest(
            CUSTOMER_ID,
            WAREHOUSE_ID,
            List.of(
                new SalesOrderItemRequest(PRODUCT_B, 5, BigDecimal.ZERO),
                new SalesOrderItemRequest(PRODUCT_A, 2, BigDecimal.ZERO)
            )
        ));
        TenantContext.clear();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Callable<SalesOrderStatus> confirmOrderOne = confirmTask(orderOne.id(), ready, start);
        Callable<SalesOrderStatus> confirmOrderTwo = confirmTask(orderTwo.id(), ready, start);

        try {
            Future<SalesOrderStatus> first = executor.submit(confirmOrderOne);
            Future<SalesOrderStatus> second = executor.submit(confirmOrderTwo);

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(SalesOrderStatus.COMPLETED);
            assertThat(second.get(15, TimeUnit.SECONDS)).isEqualTo(SalesOrderStatus.COMPLETED);

            Integer qtyA = jdbcTemplate.queryForObject(
                "select quantity_on_hand from stock_items where tenant_id = ? and warehouse_id = ? and product_id = ?",
                Integer.class,
                TENANT_ID,
                WAREHOUSE_ID,
                PRODUCT_A
            );
            Integer qtyB = jdbcTemplate.queryForObject(
                "select quantity_on_hand from stock_items where tenant_id = ? and warehouse_id = ? and product_id = ?",
                Integer.class,
                TENANT_ID,
                WAREHOUSE_ID,
                PRODUCT_B
            );
            assertThat(qtyA).isEqualTo(15);
            assertThat(qtyB).isEqualTo(11);
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private Callable<SalesOrderStatus> confirmTask(Long orderId, CountDownLatch ready, CountDownLatch start) {
        return () -> {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting to start concurrent order confirm");
            }
            TenantContext.set(TENANT_ID, 1L);
            try {
                return salesOrderService.confirmOrder(orderId).status();
            } finally {
                TenantContext.clear();
            }
        };
    }

    private void cleanup() {
        jdbcTemplate.update("delete from customer_debt_transactions where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from sales_order_items where sales_order_id in (select id from sales_orders where tenant_id = ?)", TENANT_ID);
        jdbcTemplate.update("delete from sales_orders where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from inventory_transactions where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from stock_items where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from notifications where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from notification_outbox where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from audit_logs where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from document_number_sequences where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from products where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from customers where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from warehouses where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from tenants where id = ?", TENANT_ID);
    }
}
