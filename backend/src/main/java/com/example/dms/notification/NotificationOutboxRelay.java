package com.example.dms.notification;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationOutboxRelay {

    private final NotificationOutboxRepository outboxRepository;
    private final ObjectProvider<RabbitTemplate> rabbitTemplateProvider;
    private final NotificationPersistenceService notificationPersistenceService;
    private final PlatformTransactionManager transactionManager;

    @Value("${app.queue.notifications:dms.notifications}")
    private String queue;

    @Value("${app.messaging.rabbitmq.enabled:false}")
    private boolean rabbitEnabled;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOutboxCreated(NotificationOutboxCreatedEvent event) {
        deliverInNewTransaction(event.outboxId());
    }

    @Scheduled(fixedDelayString = "${app.notification.outbox-poll-ms:15000}")
    public void pollPending() {
        var pending = outboxRepository
            .findTop50ByPublishedAtIsNullAndNextAttemptAtLessThanEqualOrderByIdAsc(Instant.now());
        for (NotificationOutbox entry : pending) {
            deliverInNewTransaction(entry.getId());
        }
    }

    void deliverInNewTransaction(Long outboxId) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.executeWithoutResult(status -> deliver(outboxId));
    }

    private void deliver(Long outboxId) {
        NotificationOutbox entry = outboxRepository.findById(outboxId).orElse(null);
        if (entry == null || entry.getPublishedAt() != null) {
            return;
        }

        NotificationEvent event = new NotificationEvent(
            entry.getTenantId(),
            entry.getType(),
            entry.getTitle(),
            entry.getMessage(),
            entry.getEventKey()
        );

        try {
            if (rabbitEnabled) {
                RabbitTemplate rabbit = rabbitTemplateProvider.getIfAvailable();
                if (rabbit == null) {
                    throw new IllegalStateException("RabbitTemplate unavailable");
                }
                rabbit.convertAndSend(queue, event);
            } else {
                notificationPersistenceService.store(event);
            }
            entry.setPublishedAt(Instant.now());
            entry.setLastError(null);
        } catch (Exception exception) {
            int nextAttempts = entry.getAttempts() + 1;
            long delaySeconds = Math.min(300L, 1L << Math.min(nextAttempts, 8));
            entry.setAttempts(nextAttempts);
            entry.setNextAttemptAt(Instant.now().plusSeconds(delaySeconds));
            entry.setLastError(exception.getMessage());
            log.warn("Notification outbox delivery deferred for id={}: {}", outboxId, exception.getMessage());
        }
        outboxRepository.save(entry);
    }
}
