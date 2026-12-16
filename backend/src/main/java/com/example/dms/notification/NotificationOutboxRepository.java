package com.example.dms.notification;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, Long> {

    List<NotificationOutbox> findTop50ByPublishedAtIsNullAndNextAttemptAtLessThanEqualOrderByIdAsc(
        Instant now
    );
}
