package tn.savebite.reservation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tn.savebite.api.ApiException;
import tn.savebite.audit.AuditService;
import tn.savebite.basket.Basket;
import tn.savebite.basket.BasketController;
import tn.savebite.basket.BasketRepository;
import tn.savebite.user.CurrentUser;
import tn.savebite.user.UserAccount;

@RestController
@RequestMapping("/api")
public class ReservationController {
    private final ReservationRepository reservations;
    private final BasketRepository baskets;
    private final CurrentUser currentUser;
    private final AuditService audit;

    public ReservationController(ReservationRepository reservations, BasketRepository baskets, CurrentUser currentUser,
                                  AuditService audit) {
        this.reservations = reservations;
        this.baskets = baskets;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    @PostMapping("/baskets/{basketId}/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CUSTOMER')")
    @Transactional
    public ReservationView reserve(@PathVariable Long basketId, Authentication authentication) {
        UserAccount customer = currentUser.require(authentication);
        Basket basket = baskets.findByIdForUpdate(basketId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Panier introuvable."));
        if (basket.getMerchant().getId().equals(customer.getId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Vous ne pouvez pas réserver votre propre panier.");
        }
        if (basket.getAvailableQuantity() < 1 || !basket.getPickupEnd().isAfter(LocalDateTime.now())) {
            throw new ApiException(HttpStatus.CONFLICT, "Ce panier n'est plus disponible.");
        }
        basket.setReservedQuantity(basket.getReservedQuantity() + 1);
        Reservation reservation = new Reservation();
        reservation.setBasket(basket);
        reservation.setCustomer(customer);
        reservation.setPickupCode(UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        Reservation saved = reservations.save(reservation);
        audit.record(customer, "RESERVATION_CREATED", "RESERVATION", saved.getId(), "Basket " + basket.getId());
        return view(saved);
    }

    @GetMapping("/reservations/mine")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<ReservationView> mine(Authentication authentication) {
        UserAccount customer = currentUser.require(authentication);
        return reservations.findAllByCustomerIdOrderByCreatedAtDesc(customer.getId()).stream()
                .map(ReservationController::view).toList();
    }

    @GetMapping("/merchant/reservations")
    @PreAuthorize("hasRole('MERCHANT')")
    public List<ReservationView> merchantReservations(Authentication authentication) {
        UserAccount merchant = currentUser.require(authentication);
        return reservations.findAllByBasketMerchantIdOrderByCreatedAtDesc(merchant.getId()).stream()
                .map(ReservationController::view).toList();
    }

    @DeleteMapping("/reservations/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable Long id, Authentication authentication) {
        UserAccount customer = currentUser.require(authentication);
        Reservation reservation = reservations.findByIdAndCustomerIdForUpdate(id, customer.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Réservation introuvable."));
        if (reservation.getStatus() != ReservationStatus.RESERVED
                || !reservation.getBasket().getPickupStart().isAfter(LocalDateTime.now())) {
            throw new ApiException(HttpStatus.CONFLICT, "Cette réservation ne peut plus être annulée.");
        }
        Basket basket = baskets.findByIdForUpdate(reservation.getBasket().getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Panier introuvable."));
        basket.setReservedQuantity(Math.max(0, basket.getReservedQuantity() - 1));
        reservation.setStatus(ReservationStatus.CANCELLED);
        audit.record(customer, "RESERVATION_CANCELLED", "RESERVATION", reservation.getId(),
                "Basket " + basket.getId());
    }

    @PostMapping("/merchant/reservations/pickup")
    @PreAuthorize("hasRole('MERCHANT')")
    @Transactional
    public ReservationView confirmPickup(@Valid @RequestBody PickupRequest request, Authentication authentication) {
        UserAccount merchant = currentUser.require(authentication);
        Reservation reservation = reservations.findByPickupCodeAndBasketMerchantIdForUpdate(
                        request.code().trim().toUpperCase(), merchant.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Code de retrait invalide."));
        if (reservation.getStatus() != ReservationStatus.RESERVED) {
            throw new ApiException(HttpStatus.CONFLICT, "Cette réservation a déjà été traitée.");
        }
        reservation.setStatus(ReservationStatus.PICKED_UP);
        audit.record(merchant, "RESERVATION_PICKED_UP", "RESERVATION", reservation.getId(),
                "Pickup confirmed with code");
        return view(reservation);
    }

    private static ReservationView view(Reservation reservation) {
        return new ReservationView(reservation.getId(), BasketController.view(reservation.getBasket()),
                reservation.getPickupCode(), reservation.getStatus().name(), reservation.getCreatedAt());
    }

    public record PickupRequest(@NotBlank String code) {}
    public record ReservationView(Long id, BasketController.BasketView basket, String pickupCode,
                                  String status, LocalDateTime createdAt) {}
}
