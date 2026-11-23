package tn.savebite.store;

import java.util.List;
import java.util.Optional;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreRepository extends JpaRepository<StoreProfile, Long> {
    Optional<StoreProfile> findByOwnerId(Long ownerId);
    List<StoreProfile> findAllByOrderByCreatedAtDesc();
    long countByOwnerId(Long ownerId);
    long countByCreatedAtBetween(Instant from, Instant until);
}
