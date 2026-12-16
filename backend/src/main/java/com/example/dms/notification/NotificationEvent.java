package com.example.dms.notification;

public record NotificationEvent(
    Long tenantId,
    String type,
    String title,
    String message,
    String eventKey
) {
    public NotificationEvent(Long tenantId, String type, String title, String message) {
        this(tenantId, type, title, message, null);
    }
}
