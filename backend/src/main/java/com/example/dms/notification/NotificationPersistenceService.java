package com.example.dms.notification;

import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Central write path for persisted notifications.
 *
 * Uses idempotent ON CONFLICT DO NOTHING when an eventKey is present, while preserving
 * time-window suppression for legacy events without an eventKey.
 */
@Service
public class NotificationPersistenceService {

    private static final Duration DUPLICATE_SUPPRESSION_WINDOW = Duration.ofMinutes(5);

    private final NotificationRepository notificationRepository;
    private final JdbcTemplate jdbcTemplate;

    public NotificationPersistenceService(NotificationRepository notificationRepository) {
        this(notificationRepository, null);
    }

    @Autowired
    public NotificationPersistenceService(
        NotificationRepository notificationRepository,
        JdbcTemplate jdbcTemplate
    ) {
        this.notificationRepository = notificationRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public void store(NotificationEvent event) {
        if (event.eventKey() != null && !event.eventKey().isBlank() && jdbcTemplate != null) {
            jdbcTemplate.update(
                "insert into notifications (tenant_id, type, title, message, read_flag, created_at, event_key) "
                    + "values (?, ?, ?, ?, false, now(), ?) "
                    + "on conflict (tenant_id, event_key) where event_key is not null do nothing",
                event.tenantId(),
                event.type(),
                event.title(),
                event.message(),
                event.eventKey()
            );
            return;
        }

        Instant duplicateCutoff = Instant.now().minus(DUPLICATE_SUPPRESSION_WINDOW);
        boolean duplicate = notificationRepository.existsByTenantIdAndTypeAndMessageAndCreatedAtAfter(
            event.tenantId(),
            event.type(),
            event.message(),
            duplicateCutoff
        );

        if (duplicate) {
            return;
        }

        notificationRepository.save(
            Notification.builder()
                .tenantId(event.tenantId())
                .type(event.type())
                .title(event.title())
                .message(event.message())
                .eventKey(event.eventKey())
                .build()
        );
    }
}
