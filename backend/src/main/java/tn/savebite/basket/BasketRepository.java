package tn.savebite.basket;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BasketRepository extends JpaRepository<Basket, Long> {
    @Query(value = """
            select b from Basket b join fetch b.merchant
            where b.quantity > b.reservedQuantity and b.pickupEnd > :now
              and (:city = '' or lower(b.merchant.city) like concat('%', lower(:city), '%'))
              and (:category = '' or lower(b.category) like concat('%', lower(:category), '%'))
            order by b.createdAt desc
            """,
            countQuery = """
                    select count(b) from Basket b
                    where b.quantity > b.reservedQuantity and b.pickupEnd > :now
                      and (:city = '' or lower(b.merchant.city) like concat('%', lower(:city), '%'))
                      and (:category = '' or lower(b.category) like concat('%', lower(:category), '%'))
                    """)
    Page<Basket> findAvailable(@Param("city") String city, @Param("category") String category,
                               @Param("now") LocalDateTime now, Pageable pageable);

    @Query("select b from Basket b join fetch b.merchant where b.merchant.id = :merchantId order by b.createdAt desc")
    List<Basket> findAllForMerchant(@Param("merchantId") Long merchantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Basket b join fetch b.merchant where b.id = :id")
    Optional<Basket> findByIdForUpdate(@Param("id") Long id);
    long countById(Long id);
    long countByMerchantId(Long merchantId);
    long countByMerchantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            Long merchantId, LocalDateTime from, LocalDateTime until);
    long countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(LocalDateTime from, LocalDateTime until);
}
