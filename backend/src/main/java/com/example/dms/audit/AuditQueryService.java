package com.example.dms.audit;

import com.example.dms.common.PageRequestPolicy;
import com.example.dms.common.TenantContext;
import com.example.dms.user.AppUser;
import com.example.dms.user.AppUserRepository;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuditQueryService {

    private static final int DEFAULT_AUDIT_PAGE_SIZE = 50;

    private final AuditLogRepository auditLogRepository;
    private final AppUserRepository userRepository;

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> listRecent() {
        return listRecent(0, DEFAULT_AUDIT_PAGE_SIZE);
    }

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> listRecent(int page, int size) {
        Long tenantId = TenantContext.tenantRequired();
        Page<AuditLog> logs = auditLogRepository.findByTenantIdOrderByCreatedAtDescIdDesc(
            tenantId,
            PageRequest.of(PageRequestPolicy.page(page), PageRequestPolicy.size(size))
        );
        Set<Long> actorIds = logs.stream()
            .map(AuditLog::getActorId)
            .filter(Objects::nonNull)
            .filter(actorId -> actorId > 0)
            .collect(Collectors.toSet());

        Map<Long, AppUser> actorsById = actorIds.isEmpty()
            ? Map.of()
            : userRepository.findByTenantIdAndIdIn(tenantId, actorIds)
                .stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));

        return logs.map((log) -> toResponse(log, actorsById.get(log.getActorId())));
    }

    private AuditLogResponse toResponse(AuditLog log, AppUser actor) {
        return new AuditLogResponse(
            log.getId(),
            log.getActorId(),
            resolveActorName(log.getActorId(), actor),
            log.getAction(),
            log.getEntityType(),
            log.getEntityId(),
            log.getNewValue(),
            log.getCreatedAt()
        );
    }

    private String resolveActorName(Long actorId, AppUser actor) {
        if (actorId == null || actorId == 0) {
            return "System";
        }
        if (actor == null) {
            return "User #" + actorId;
        }
        if (actor.getFullName() != null && !actor.getFullName().isBlank()) {
            return actor.getFullName();
        }
        return actor.getUsername();
    }
}
