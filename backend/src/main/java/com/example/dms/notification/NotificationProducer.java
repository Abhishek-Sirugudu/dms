package com.example.dms.notification;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationProducer {

    private final NotificationOutboxRepository outboxRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public void publish(Long tenantId, String type, String title, String message) {
        NotificationOutbox saved = outboxRepository.save(
            NotificationOutbox.builder()
                .tenantId(tenantId)
                .eventKey(UUID.randomUUID().toString())
                .type(type)
                .title(title)
                .message(message)
                .build()
        );
        eventPublisher.publishEvent(new NotificationOutboxCreatedEvent(saved.getId()));
    }
}
