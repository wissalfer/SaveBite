package tn.savebite.audit;

import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
    @Query("""
            select a from AuditLog a left join fetch a.actor
            where (:actorId is null or a.actor.id = :actorId)
              and (:action is null or a.action = :action)
              and (:from is null or a.createdAt >= :from)
              and (:until is null or a.createdAt < :until)
            order by a.createdAt desc
            """)
    Page<AuditLog> search(@Param("actorId") Long actorId, @Param("action") String action,
                          @Param("from") Instant from, @Param("until") Instant until, Pageable pageable);

    @Modifying
    @Query("update AuditLog a set a.actor = null where a.actor.id = :actorId")
    void unlinkActor(@Param("actorId") Long actorId);
}
