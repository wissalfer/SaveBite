package tn.savebite.reservation;

import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {
    @Query("select r from Reservation r join fetch r.basket b join fetch b.merchant where r.customer.id = :customerId order by r.createdAt desc")
    List<Reservation> findAllByCustomerIdOrderByCreatedAtDesc(Long customerId);

    @Query("select r from Reservation r join fetch r.basket b join fetch b.merchant where b.merchant.id = :merchantId order by r.createdAt desc")
    List<Reservation> findAllByBasketMerchantIdOrderByCreatedAtDesc(Long merchantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reservation r join fetch r.basket b join fetch b.merchant where r.id = :id and r.customer.id = :customerId")
    Optional<Reservation> findByIdAndCustomerIdForUpdate(@Param("id") Long id, @Param("customerId") Long customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reservation r join fetch r.basket b join fetch b.merchant where r.pickupCode = :code and b.merchant.id = :merchantId")
    Optional<Reservation> findByPickupCodeAndBasketMerchantIdForUpdate(@Param("code") String code,
                                                                       @Param("merchantId") Long merchantId);
    long countByBasketId(Long basketId);
    long countByCustomerId(Long customerId);
    long countByBasketMerchantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanAndStatusNot(
            Long merchantId, LocalDateTime from, LocalDateTime until, ReservationStatus status);
    long countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(LocalDateTime from, LocalDateTime until);
}
