package tn.savebite.basket;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import tn.savebite.api.ApiException;
import tn.savebite.audit.AuditService;
import tn.savebite.reservation.ReservationRepository;
import tn.savebite.reservation.ReservationStatus;
import tn.savebite.store.StoreRepository;
import tn.savebite.user.CurrentUser;
import tn.savebite.user.UserAccount;

@RestController
@RequestMapping("/api")
@Validated
public class BasketController {
    private final BasketRepository baskets;
    private final ReservationRepository reservations;
    private final CurrentUser currentUser;
    private final StoreRepository stores;
    private final AuditService audit;
    private final PriceSuggestionService priceSuggestions;

    public BasketController(BasketRepository baskets, ReservationRepository reservations, CurrentUser currentUser,
                            StoreRepository stores, AuditService audit, PriceSuggestionService priceSuggestions) {
        this.baskets = baskets;
        this.reservations = reservations;
        this.currentUser = currentUser;
        this.stores = stores;
        this.audit = audit;
        this.priceSuggestions = priceSuggestions;
    }

    @GetMapping("/baskets")
    public ResponseEntity<List<BasketView>> list(@RequestParam(required = false) String city,
                                                 @RequestParam(required = false) String category,
                                                 @RequestParam(defaultValue = "0") @jakarta.validation.constraints.Min(0) int page,
                                                 @RequestParam(defaultValue = "12") @jakarta.validation.constraints.Min(1) int size) {
        Page<Basket> results = baskets.findAvailable(cleanFilter(city), cleanFilter(category), LocalDateTime.now(),
                PageRequest.of(page, Math.min(size, 50)));
        return ResponseEntity.ok()
                .header("X-Total-Count", Long.toString(results.getTotalElements()))
                .header("X-Total-Pages", Integer.toString(results.getTotalPages()))
                .body(results.getContent().stream().map(BasketController::view).toList());
    }

    @GetMapping("/merchant/baskets")
    @PreAuthorize("hasRole('MERCHANT')")
    public List<BasketView> merchantBaskets(Authentication authentication) {
        UserAccount merchant = currentUser.require(authentication);
        return baskets.findAllForMerchant(merchant.getId()).stream().map(BasketController::view).toList();
    }

    @PostMapping("/baskets")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('MERCHANT')")
    @Transactional
    public BasketView create(@Valid @RequestBody BasketRequest request, Authentication authentication) {
        UserAccount merchant = currentUser.require(authentication);
        requireStore(merchant);
        validatePickupWindow(request.pickupStart(), request.pickupEnd());
        Basket basket = new Basket();
        apply(basket, request);
        basket.setMerchant(merchant);
        Basket saved = baskets.save(basket);
        audit.record(merchant, "BASKET_CREATED", "BASKET", saved.getId(), "Basket published");
        return view(saved);
    }

    @PutMapping("/baskets/{id}")
    @PreAuthorize("hasRole('MERCHANT')")
    @Transactional
    public BasketView update(@PathVariable Long id, @Valid @RequestBody BasketRequest request,
                             Authentication authentication) {
        UserAccount merchant = currentUser.require(authentication);
        requireStore(merchant);
        Basket basket = baskets.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Panier introuvable."));
        if (!basket.getMerchant().getId().equals(merchant.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Ce panier appartient à un autre commerce.");
        }
        if (reservations.countByBasketId(id) > 0 || basket.getPickupEnd().isBefore(LocalDateTime.now())) {
            throw new ApiException(HttpStatus.CONFLICT, "Un panier réservé ou expiré ne peut plus être modifié.");
        }
        validatePickupWindow(request.pickupStart(), request.pickupEnd());
        apply(basket, request);
        Basket saved = baskets.save(basket);
        audit.record(merchant, "BASKET_UPDATED", "BASKET", saved.getId(), "Basket updated before reservation");
        return view(saved);
    }

    @DeleteMapping("/baskets/{id}")
    @PreAuthorize("hasRole('MERCHANT')")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, Authentication authentication) {
        UserAccount merchant = currentUser.require(authentication);
        Basket basket = baskets.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Panier introuvable."));
        if (!basket.getMerchant().getId().equals(merchant.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Ce panier appartient à un autre commerce.");
        }
        if (reservations.countByBasketId(id) > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "Un panier ayant un historique de réservation ne peut pas être supprimé.");
        }
        audit.record(merchant, "BASKET_DELETED", "BASKET", id, "Unreserved basket deleted");
        baskets.delete(basket);
    }

    @GetMapping("/merchant/dashboard")
    @PreAuthorize("hasRole('MERCHANT')")
    public Dashboard dashboard(@RequestParam(required = false) LocalDate from,
                               @RequestParam(required = false) LocalDate to,
                               Authentication authentication) {
        UserAccount merchant = currentUser.require(authentication);
        validateRange(from, to);
        LocalDateTime start = from == null ? LocalDate.of(1970, 1, 1).atStartOfDay() : from.atStartOfDay();
        LocalDateTime end = to == null ? LocalDateTime.now().plusNanos(1) : to.plusDays(1).atStartOfDay();
        List<Basket> mine = baskets.findAllForMerchant(merchant.getId()).stream()
                .filter(basket -> inRange(basket.getCreatedAt(), start, end))
                .toList();
        return new Dashboard(mine.size(),
                reservations.countByBasketMerchantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanAndStatusNot(
                        merchant.getId(), start, end, ReservationStatus.CANCELLED),
                mine.stream().mapToLong(Basket::getAvailableQuantity).sum(), from, to);
    }

    @PostMapping("/merchant/price-suggestion")
    @PreAuthorize("hasRole('MERCHANT')")
    @Transactional
    public PriceSuggestion suggest(@Valid @RequestBody SuggestionRequest request, Authentication authentication) {
        PriceSuggestion suggestion = priceSuggestions.suggest(
                request.category(), request.originalPrice(), request.remainingQuantity(), request.closingTime());
        audit.record(currentUser.require(authentication), "PRICE_SUGGESTED", "BASKET", null,
                "Indicative discount range " + suggestion.minDiscountPercent() + "-"
                        + suggestion.maxDiscountPercent() + " percent");
        return suggestion;
    }

    private void requireStore(UserAccount owner) {
        if (stores.findByOwnerId(owner.getId()).isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "Créez une fiche commerce avant de publier un panier.");
        }
    }

    private static String cleanFilter(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean inRange(LocalDateTime value, LocalDateTime start, LocalDateTime end) {
        return !value.isBefore(start) && value.isBefore(end);
    }

    private static void validateRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La date de début doit précéder la date de fin.");
        }
    }

    private static void validatePickupWindow(LocalDateTime start, LocalDateTime end) {
        if (start.isBefore(LocalDateTime.now()) || !end.isAfter(start)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le retrait doit être futur et sa fin postérieure à son début.");
        }
    }

    private static void apply(Basket basket, BasketRequest request) {
        if (request.price().compareTo(request.originalPrice()) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le prix du panier ne peut pas dépasser son prix habituel.");
        }
        basket.setTitle(request.title().trim());
        basket.setDescription(request.description().trim());
        basket.setCategory(request.category().trim());
        basket.setQuantity(request.quantity());
        basket.setOriginalPrice(request.originalPrice());
        basket.setPrice(request.price());
        basket.setPickupStart(request.pickupStart());
        basket.setPickupEnd(request.pickupEnd());
    }

    public static BasketView view(Basket basket) {
        UserAccount merchant = basket.getMerchant();
        return new BasketView(basket.getId(), basket.getTitle(), basket.getDescription(), basket.getCategory(),
                basket.getQuantity(), basket.getAvailableQuantity(), basket.getOriginalPrice(), basket.getPrice(),
                basket.getPickupStart(), basket.getPickupEnd(), merchant.getBusinessName(), merchant.getCity(), merchant.getAddress());
    }

    public record BasketRequest(@NotBlank @Size(max = 120) String title,
                                @NotBlank @Size(max = 500) String description,
                                @NotBlank @Size(max = 80) String category,
                                @Min(1) int quantity,
                                @NotNull @DecimalMin("0.01") BigDecimal originalPrice,
                                @NotNull @DecimalMin("0.01") BigDecimal price,
                                @NotNull LocalDateTime pickupStart,
                                @NotNull LocalDateTime pickupEnd) {}
    public record BasketView(Long id, String title, String description, String category, int quantity,
                             int availableQuantity, BigDecimal originalPrice, BigDecimal price,
                             LocalDateTime pickupStart, LocalDateTime pickupEnd, String businessName,
                             String city, String address) {}
    public record Dashboard(long basketsPublished, long basketsReserved, long basketsAvailable,
                            LocalDate from, LocalDate to) {}
    public record SuggestionRequest(@NotBlank String category, @NotNull @DecimalMin("0.01") BigDecimal originalPrice,
                                    @Min(1) int remainingQuantity, @NotNull LocalDateTime closingTime) {}
    public record PriceSuggestion(int minDiscountPercent, int maxDiscountPercent, BigDecimal suggestedPrice) {}
}
