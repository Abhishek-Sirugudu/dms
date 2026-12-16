package com.example.dms.sales;

import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class SalesOrderLedgerReconciliationService {

    private static final String RECONCILIATION_SQL = """
        SELECT
            so.tenant_id,
            so.id AS sales_order_id,
            so.code AS order_code,
            COALESCE(so.paid_amount, 0) AS order_paid_amount,
            COALESCE(so.total_amount, 0) - COALESCE(ledger.remaining_amount, 0) AS ledger_paid_amount,
            COALESCE(so.debt_amount, 0) AS order_debt_amount,
            COALESCE(ledger.remaining_amount, 0) AS ledger_debt_amount
        FROM sales_orders so
        LEFT JOIN (
            SELECT
                tenant_id,
                source_id,
                SUM(remaining_amount) AS remaining_amount
            FROM customer_debt_transactions
            WHERE source_type = 'SALES_ORDER'
              AND direction = 'INCREASE'
            GROUP BY tenant_id, source_id
        ) ledger
          ON ledger.tenant_id = so.tenant_id
         AND ledger.source_id = so.id
        WHERE so.status = 'COMPLETED'
          AND (
              COALESCE(so.debt_amount, 0) <> COALESCE(ledger.remaining_amount, 0)
              OR COALESCE(so.paid_amount, 0) <> (COALESCE(so.total_amount, 0) - COALESCE(ledger.remaining_amount, 0))
          )
        ORDER BY so.tenant_id, so.id
        """;

    private final JdbcTemplate jdbcTemplate;

    public record SalesOrderLedgerDrift(
        Long tenantId,
        Long salesOrderId,
        String orderCode,
        BigDecimal orderPaidAmount,
        BigDecimal ledgerPaidAmount,
        BigDecimal orderDebtAmount,
        BigDecimal ledgerDebtAmount
    ) {}

    @Transactional(readOnly = true)
    public List<SalesOrderLedgerDrift> reconcileAll() {
        return jdbcTemplate.query(
            RECONCILIATION_SQL,
            (rs, rowNum) -> new SalesOrderLedgerDrift(
                rs.getLong("tenant_id"),
                rs.getLong("sales_order_id"),
                rs.getString("order_code"),
                rs.getBigDecimal("order_paid_amount"),
                rs.getBigDecimal("ledger_paid_amount"),
                rs.getBigDecimal("order_debt_amount"),
                rs.getBigDecimal("ledger_debt_amount")
            )
        );
    }

    @Scheduled(cron = "${app.reconciliation.cron:0 */15 * * * *}")
    public void verifyLedgerConsistency() {
        List<SalesOrderLedgerDrift> drifts = reconcileAll();
        if (drifts.isEmpty()) {
            return;
        }
        for (SalesOrderLedgerDrift drift : drifts) {
            log.error(
                "SalesOrder ledger drift detected: tenantId={}, salesOrderId={}, code={}, orderPaid={}, ledgerPaid={}, orderDebt={}, ledgerDebt={}",
                drift.tenantId(),
                drift.salesOrderId(),
                drift.orderCode(),
                drift.orderPaidAmount(),
                drift.ledgerPaidAmount(),
                drift.orderDebtAmount(),
                drift.ledgerDebtAmount()
            );
        }
    }
}
