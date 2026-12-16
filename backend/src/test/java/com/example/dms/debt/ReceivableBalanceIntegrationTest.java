package com.example.dms.debt;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ReceivableBalanceIntegrationTest {

    @Autowired
    private CustomerDebtRepository customerDebtRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void paymentLedgerEntryMustNotBeSubtractedTwiceFromRemainingReceivable() {
        long tenantId = 999_001L;
        long customerId = 999_002L;

        jdbcTemplate.update(
            "insert into tenants(id, name, active, tenant_code) values (?, ?, true, ?) on conflict do nothing",
            tenantId,
            "Receivable Test Tenant",
            "recv-test"
        );
        jdbcTemplate.update(
            "insert into customers(id, tenant_id, name, credit_limit, payment_term_days, active) values (?, ?, ?, 0, 30, true) on conflict do nothing",
            customerId,
            tenantId,
            "Receivable Test Customer"
        );

        customerDebtRepository.save(
            CustomerDebtTransaction.builder()
                .tenantId(tenantId)
                .customerId(customerId)
                .sourceType("SALES_ORDER")
                .sourceId(1L)
                .direction("INCREASE")
                .amount(new BigDecimal("100.00"))
                .remainingAmount(new BigDecimal("60.00"))
                .createdBy(1L)
                .build()
        );
        customerDebtRepository.save(
            CustomerDebtTransaction.builder()
                .tenantId(tenantId)
                .customerId(customerId)
                .sourceType("PAYMENT")
                .sourceId(2L)
                .direction("DECREASE")
                .amount(new BigDecimal("40.00"))
                .remainingAmount(BigDecimal.ZERO)
                .createdBy(1L)
                .build()
        );
        customerDebtRepository.flush();

        assertThat(customerDebtRepository.balance(tenantId, customerId))
            .isEqualByComparingTo("60.00");
    }
}
