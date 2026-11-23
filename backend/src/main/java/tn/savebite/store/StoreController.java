package tn.savebite.store;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tn.savebite.api.ApiException;
import tn.savebite.audit.AuditService;
import tn.savebite.basket.BasketRepository;
import tn.savebite.user.CurrentUser;
import tn.savebite.user.UserAccount;
import tn.savebite.user.UserRepository;

@RestController
@RequestMapping("/api/merchant/store")
@PreAuthorize("hasRole('MERCHANT')")
public class StoreController {
    private final StoreRepository stores;
    private final BasketRepository baskets;
    private final CurrentUser currentUser;
    private final UserRepository users;
    private final AuditService audit;

    public StoreController(StoreRepository stores, BasketRepository baskets, CurrentUser currentUser,
                           UserRepository users, AuditService audit) {
        this.stores = stores;
        this.baskets = baskets;
        this.currentUser = currentUser;
        this.users = users;
        this.audit = audit;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public StoreView create(@Valid @RequestBody StoreRequest request, Authentication authentication) {
        UserAccount owner = currentUser.require(authentication);
        if (stores.findByOwnerId(owner.getId()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "Ce commerce possède déjà une fiche.");
        }
        owner.setBusinessName(request.businessName().trim());
        owner.setCity(request.city().trim());
        owner.setAddress(cleanAddress(request.address()));
        users.save(owner);
        StoreProfile store = new StoreProfile();
        store.setOwner(owner);
        apply(store, request);
        StoreProfile saved = stores.save(store);
        audit.record(owner, "STORE_CREATED", "STORE", saved.getId(), "Store profile created");
        return view(saved);
    }

    @GetMapping
    @Transactional(readOnly = true)
    public StoreView read(Authentication authentication) {
        return view(requireStore(currentUser.require(authentication)));
    }

    @PutMapping
    @Transactional
    public StoreView update(@Valid @RequestBody StoreRequest request, Authentication authentication) {
        UserAccount owner = currentUser.require(authentication);
        StoreProfile store = requireStore(owner);
        apply(store, request);
        owner.setBusinessName(store.getBusinessName());
        owner.setCity(store.getCity());
        owner.setAddress(store.getAddress());
        users.save(owner);
        audit.record(owner, "STORE_UPDATED", "STORE", store.getId(), "Store profile updated");
        return view(store);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(Authentication authentication) {
        UserAccount owner = currentUser.require(authentication);
        StoreProfile store = requireStore(owner);
        if (baskets.countByMerchantId(owner.getId()) > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "La fiche ne peut pas être supprimée après la publication d'un panier.");
        }
        audit.record(owner, "STORE_DELETED", "STORE", store.getId(), "Store profile deleted");
        stores.delete(store);
        owner.setBusinessName(null);
        owner.setCity(null);
        owner.setAddress(null);
        users.save(owner);
    }

    private StoreProfile requireStore(UserAccount owner) {
        return stores.findByOwnerId(owner.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Fiche commerce introuvable."));
    }

    private static void apply(StoreProfile store, StoreRequest request) {
        store.setBusinessName(request.businessName().trim());
        store.setCity(request.city().trim());
        store.setAddress(cleanAddress(request.address()));
    }

    private static String cleanAddress(String address) {
        return address == null || address.isBlank() ? null : address.trim();
    }

    private static StoreView view(StoreProfile store) {
        return new StoreView(store.getId(), store.getOwner().getId(), store.getBusinessName(), store.getCity(),
                store.getAddress(), store.getCreatedAt(), store.getUpdatedAt());
    }

    public record StoreRequest(@NotBlank @Size(max = 150) String businessName,
                               @NotBlank @Size(max = 100) String city,
                               @Size(max = 240) String address) {}
    public record StoreView(Long id, Long ownerId, String businessName, String city, String address,
                            java.time.Instant createdAt, java.time.Instant updatedAt) {}
}
