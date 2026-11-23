package tn.savebite.audit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.data.domain.PageRequest;
import tn.savebite.user.UserAccount;

@Service
public class AuditService {
    private final AuditLogRepository logs;

    public AuditService(AuditLogRepository logs) {
        this.logs = logs;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UserAccount actor, String action, String entityType, Long entityId, String details) {
        AuditLog entry = new AuditLog();
        entry.setActor(actor);
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setDetails(details);
        logs.save(entry);
    }

    public void unlinkActor(Long actorId) {
        logs.unlinkActor(actorId);
    }

    @Transactional(readOnly = true)
    public java.util.List<AuditEntry> search(Long actorId, String action, LocalDate from, LocalDate to) {
        Instant start = from == null ? null : from.atStartOfDay(ZoneId.systemDefault()).toInstant();
        Instant until = to == null ? null : to.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant();
        return logs.search(actorId, action == null || action.isBlank() ? null : action,
                        start, until, PageRequest.of(0, 100))
                .map(entry -> new AuditEntry(entry.getId(), entry.getActorEmail(), entry.getAction(),
                        entry.getEntityType(), entry.getEntityId(), entry.getDetails(), entry.getCreatedAt()))
                .getContent();
    }

    public record AuditEntry(Long id, String actorEmail, String action, String entityType,
                             Long entityId, String details, Instant createdAt) {}
}
