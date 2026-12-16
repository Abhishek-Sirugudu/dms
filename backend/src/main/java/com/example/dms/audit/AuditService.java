package com.example.dms.audit;

import com.example.dms.common.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuditService {

    private static final int MAX_IP_LENGTH = 64;
    private static final int MAX_USER_AGENT_LENGTH = 512;

    private final AuditLogRepository auditLogRepository;

    public void log(String action, String entityType, Long entityId, String newValue) {
        log(
            TenantContext.tenantRequired(),
            TenantContext.userOrZero(),
            action,
            entityType,
            entityId,
            newValue,
            null,
            null
        );
    }

    public void log(
        Long tenantId,
        Long actorId,
        String action,
        String entityType,
        Long entityId,
        String newValue,
        String ipAddress,
        String userAgent
    ) {
        auditLogRepository.save(
            AuditLog.builder()
                .tenantId(tenantId)
                .actorId(actorId == null ? 0L : actorId)
                .action(action)
                .entityType(entityType)
                .entityId(entityId)
                .newValue(newValue)
                .ipAddress(truncate(ipAddress, MAX_IP_LENGTH))
                .userAgent(truncate(userAgent, MAX_USER_AGENT_LENGTH))
                .build()
        );
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }
}
