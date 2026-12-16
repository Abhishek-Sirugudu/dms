package com.example.dms.sales;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.dms.common.TenantContext;
import com.example.dms.payment.PaymentService;
import com.example.dms.payment.RecordSalesOrderPaymentRequest;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SalesOrderLedgerReconciliationTest {

    @Autowired
    private SalesOrderService salesOrderService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private SalesOrderLedgerReconciliationService reconciliationService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void salesOrderDenormalizedAmountsAgreeWithLedgerAcrossConfirmPartialPayFinalPayAndDetectDrift() {
        long tenantId = 666_101L;
        long userId = 666_102L;
        long warehouseId = 666_103L;
        long productId = 666_104L;
        long customerId = 666_105L;

        jdbcTemplate.update(
            "insert into tenants(id, name, active, tenant_code) values (?, 'Recon Tenant', true, 'recon-tenant') on conflict do nothing",
            tenantId
        );
        jdbcTemplate.update(
            "insert into warehouses(id, tenant_id, name) values (?, ?, 'Recon WH') on conflict do nothing",
            warehouseId,
            tenantId
        );
        jdbcTemplate.update(
            "insert into products(id, tenant_id, name, sku, cost_price, selling_price, min_stock, active) " +
                "values (?, ?, 'Recon Product', 'PRD-RECON-1', 50, 100, 1, true) on conflict do nothing",
            productId,
            tenantId
        );
        jdbcTemplate.update(
            "insert into stock_items(tenant_id, warehouse_id, product_id, quantity_on_hand, version) " +
                "values (?, ?, ?, 20, 0) on conflict do nothing",
            tenantId,
            warehouseId,
            productId
        );
        jdbcTemplate.update(
            "insert into customers(id, tenant_id, name, credit_limit, payment_term_days, active) values (?, ?, 'Recon Customer', 10000, 30, true) on conflict do nothing",
            customerId,
            tenantId
        );

        TenantContext.set(tenantId, userId);

        SalesOrderDetailResponse created = salesOrderService.createOrder(
            new CreateSalesOrderRequest(
                customerId,
                warehouseId,
                List.of(new SalesOrderItemRequest(productId, 3, BigDecimal.ZERO))
            )
        );
        salesOrderService.confirmOrder(created.id());
        assertThat(reconciliationService.reconcileAll())
            .noneMatch(d -> d.salesOrderId().equals(created.id()));

        paymentService.recordSalesOrderPayment(
            new RecordSalesOrderPaymentRequest(created.id(), new BigDecimal("100.00"), "Partial", "recon-pay-1")
        );
        assertThat(reconciliationService.reconcileAll())
            .noneMatch(d -> d.salesOrderId().equals(created.id()));

        paymentService.recordSalesOrderPayment(
            new RecordSalesOrderPaymentRequest(created.id(), new BigDecimal("200.00"), "Final", "recon-pay-2")
        );
        assertThat(reconciliationService.reconcileAll())
            .noneMatch(d -> d.salesOrderId().equals(created.id()));

        jdbcTemplate.update(
            "UPDATE sales_orders SET debt_amount = 10.00 WHERE id = ? AND tenant_id = ?",
            created.id(),
            tenantId
        );

        assertThat(reconciliationService.reconcileAll())
            .anySatisfy(drift -> {
                assertThat(drift.salesOrderId()).isEqualTo(created.id());
                assertThat(drift.orderDebtAmount()).isEqualByComparingTo("10.00");
                assertThat(drift.ledgerDebtAmount()).isEqualByComparingTo("0.00");
            });
    }
}
