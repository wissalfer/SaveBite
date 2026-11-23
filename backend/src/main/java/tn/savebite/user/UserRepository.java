package tn.savebite.user;

import java.util.List;
import java.util.Optional;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<UserAccount, Long> {
    Optional<UserAccount> findByEmailIgnoreCase(String email);
    List<UserAccount> findAllByOrderByCreatedAtDesc();
    long countByRole(Role role);
    long countBySuspendedTrue();
    long countByCreatedAtBetween(Instant from, Instant until);
    long countByRoleAndCreatedAtBetween(Role role, Instant from, Instant until);
}
