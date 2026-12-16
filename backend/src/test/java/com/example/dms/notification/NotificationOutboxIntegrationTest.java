package com.example.dms.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@ActiveProfiles("test")
class NotificationOutboxIntegrationTest {

    @Autowired
    private NotificationProducer notificationProducer;

    @Autowired
    private NotificationOutboxRepository notificationOutboxRepository;

    @Autowired
    private NotificationPersistenceService notificationPersistenceService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void rollbackLeavesNoOutboxOrNotificationRow() {
        long tenantId = 777_101L;
        String uniqueTitle = "Rollback-" + UUID.randomUUID();
        jdbcTemplate.update(
            "INSERT INTO tenants(id, name, active, tenant_code) VALUES (?, 'Outbox Rollback Tenant', true, 'outbox-rb') ON CONFLICT DO NOTHING",
            tenantId
        );

        try {
            transactionTemplate.executeWithoutResult(status -> {
                notificationProducer.publish(tenantId, "TEST_EVENT", uniqueTitle, "Should roll back");
                status.setRollbackOnly();
            });

            Integer outboxCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM notification_outbox WHERE tenant_id = ? AND title = ?",
                Integer.class,
                tenantId,
                uniqueTitle
            );
            Integer notificationCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM notifications WHERE tenant_id = ? AND title = ?",
                Integer.class,
                tenantId,
                uniqueTitle
            );

            assertThat(outboxCount).isZero();
            assertThat(notificationCount).isZero();
        } finally {
            jdbcTemplate.update("DELETE FROM tenants WHERE id = ?", tenantId);
        }
    }

    @Test
    void duplicateDeliveryWithSameEventKeyIsIgnored() {
        long tenantId = 777_102L;
        String eventKey = "dup-" + UUID.randomUUID();
        jdbcTemplate.update(
            "INSERT INTO tenants(id, name, active, tenant_code) VALUES (?, 'Outbox Tenant', true, 'outbox-tenant') ON CONFLICT DO NOTHING",
            tenantId
        );

        try {
            NotificationEvent event = new NotificationEvent(
                tenantId,
                "TEST_EVENT",
                "Duplicate check",
                "Should store once",
                eventKey
            );

            notificationPersistenceService.store(event);
            notificationPersistenceService.store(event);

            Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM notifications WHERE tenant_id = ? AND event_key = ?",
                Integer.class,
                tenantId,
                eventKey
            );
            assertThat(count).isEqualTo(1);
        } finally {
            jdbcTemplate.update("DELETE FROM notifications WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tenants WHERE id = ?", tenantId);
        }
    }
}
