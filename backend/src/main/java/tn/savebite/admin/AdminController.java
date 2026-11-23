package tn.savebite.admin;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tn.savebite.api.ApiException;
import tn.savebite.audit.AuditService;
import tn.savebite.basket.BasketRepository;
import tn.savebite.reservation.ReservationRepository;
import tn.savebite.store.StoreProfile;
import tn.savebite.store.StoreRepository;
import tn.savebite.user.CurrentUser;
import tn.savebite.user.Role;
import tn.savebite.user.UserAccount;
import tn.savebite.user.UserRepository;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {
    private final UserRepository users;
    private final BasketRepository baskets;
    private final ReservationRepository reservations;
    private final StoreRepository stores;
    private final PasswordEncoder passwordEncoder;
    private final CurrentUser currentUser;
    private final AuditService audit;

    public AdminController(UserRepository users, BasketRepository baskets, ReservationRepository reservations,
                           StoreRepository stores, PasswordEncoder passwordEncoder, CurrentUser currentUser,
                           AuditService audit) {
        this.users = users;
        this.baskets = baskets;
        this.reservations = reservations;
        this.stores = stores;
        this.passwordEncoder = passwordEncoder;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    @GetMapping("/dashboard")
    public Dashboard dashboard(@RequestParam(required = false) LocalDate from,
                               @RequestParam(required = false) LocalDate to) {
        validateRange(from, to);
        var start = (from == null ? LocalDate.of(1970, 1, 1) : from).atStartOfDay()
                .atZone(ZoneId.systemDefault()).toInstant();
        var until = (to == null ? LocalDate.now() : to).plusDays(1)
                .atStartOfDay().atZone(ZoneId.systemDefault()).toInstant();
        var localStart = from == null ? LocalDate.of(1970, 1, 1).atStartOfDay() : from.atStartOfDay();
        var localUntil = (to == null ? LocalDate.now() : to).plusDays(1).atStartOfDay();
        return new Dashboard(
                users.countByCreatedAtBetween(start, until),
                users.countByRoleAndCreatedAtBetween(Role.CUSTOMER, start, until),
                users.countByRoleAndCreatedAtBetween(Role.MERCHANT, start, until),
                users.countBySuspendedTrue(),
                stores.countByCreatedAtBetween(start, until),
                baskets.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(localStart, localUntil),
                reservations.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(localStart, localUntil),
                from, to);
    }

    @GetMapping("/users")
    public List<UserView> users() {
        return users.findAllByOrderByCreatedAtDesc().stream().map(AdminController::view).toList();
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public UserView createUser(@Valid @RequestBody CreateUserRequest request, Authentication authentication) {
        UserAccount administrator = currentUser.require(authentication);
        String email = request.email().trim().toLowerCase();
        if (users.findByEmailIgnoreCase(email).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "Cette adresse e-mail est déjà utilisée.");
        }
        Role role = parseRole(request.role());
        UserAccount user = new UserAccount();
        user.setName(request.name().trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(role);
        if (role == Role.MERCHANT) {
            requireStoreFields(request.businessName(), request.city());
            user.setBusinessName(request.businessName().trim());
            user.setCity(request.city().trim());
            user.setAddress(cleanAddress(request.address()));
        }
        UserAccount saved = users.save(user);
        if (role == Role.MERCHANT) {
            StoreProfile store = new StoreProfile();
            store.setOwner(saved);
            store.setBusinessName(saved.getBusinessName());
            store.setCity(saved.getCity());
            store.setAddress(saved.getAddress());
            stores.save(store);
        }
        audit.record(administrator, "USER_CREATED", "USER", saved.getId(), "Role " + role.name());
        return view(saved);
    }

    @PutMapping("/users/{id}")
    @Transactional
    public UserView updateUser(@PathVariable Long id, @Valid @RequestBody UpdateUserRequest request,
                               Authentication authentication) {
        UserAccount administrator = currentUser.require(authentication);
        UserAccount user = users.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Compte introuvable."));
        user.setName(request.name().trim());
        if (user.getRole() == Role.MERCHANT) {
            requireStoreFields(request.businessName(), request.city());
            user.setBusinessName(request.businessName().trim());
            user.setCity(request.city().trim());
            user.setAddress(cleanAddress(request.address()));
            stores.findByOwnerId(user.getId()).ifPresent(store -> {
                store.setBusinessName(user.getBusinessName());
                store.setCity(user.getCity());
                store.setAddress(user.getAddress());
            });
        }
        UserAccount saved = users.save(user);
        audit.record(administrator, "USER_UPDATED", "USER", saved.getId(), "Account profile updated");
        return view(saved);
    }

    @DeleteMapping("/users/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteUser(@PathVariable Long id, Authentication authentication) {
        UserAccount administrator = currentUser.require(authentication);
        UserAccount user = users.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Compte introuvable."));
        if (user.getRole() == Role.ADMIN) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Un compte administrateur ne peut pas être supprimé ici.");
        }
        if (baskets.countByMerchantId(id) > 0 || reservations.countByCustomerId(id) > 0) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Un compte associé à des paniers ou réservations doit être suspendu, pas supprimé.");
        }
        stores.findByOwnerId(id).ifPresent(stores::delete);
        audit.record(administrator, "USER_DELETED", "USER", id, "Account " + user.getEmail() + " deleted");
        audit.unlinkActor(id);
        users.delete(user);
    }

    @PutMapping("/users/{id}/suspension")
    @Transactional
    public UserView setSuspension(@PathVariable Long id, @RequestParam boolean suspended,
                                  Authentication authentication) {
        UserAccount administrator = currentUser.require(authentication);
        UserAccount user = users.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Compte introuvable."));
        if (user.getRole() == Role.ADMIN) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Un compte administrateur ne peut pas être suspendu ici.");
        }
        user.setSuspended(suspended);
        UserAccount saved = users.save(user);
        audit.record(administrator, suspended ? "USER_SUSPENDED" : "USER_REACTIVATED",
                "USER", saved.getId(), "Account suspension changed");
        return view(saved);
    }

    @GetMapping("/stores")
    public List<StoreView> stores() {
        return stores.findAllByOrderByCreatedAtDesc().stream().map(AdminController::storeView).toList();
    }

    @GetMapping("/audit")
    public List<AuditService.AuditEntry> auditLog(@RequestParam(required = false) Long actorId,
                                                  @RequestParam(required = false) String action,
                                                  @RequestParam(required = false) LocalDate from,
                                                  @RequestParam(required = false) LocalDate to) {
        validateRange(from, to);
        return audit.search(actorId, action, from, to);
    }

    private static Role parseRole(String role) {
        try {
            return Role.valueOf(role.trim().toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Rôle inconnu.");
        }
    }

    private static void requireStoreFields(String businessName, String city) {
        if (businessName == null || businessName.isBlank() || city == null || city.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le nom du commerce et la ville sont requis.");
        }
    }

    private static String cleanAddress(String address) {
        return address == null || address.isBlank() ? null : address.trim();
    }

    private static void validateRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La date de début doit précéder la date de fin.");
        }
    }

    private static UserView view(UserAccount user) {
        return new UserView(user.getId(), user.getName(), user.getEmail(), user.getRole().name(),
                user.getBusinessName(), user.getCity(), user.isSuspended());
    }

    private static StoreView storeView(StoreProfile store) {
        return new StoreView(store.getId(), store.getOwner().getId(), store.getBusinessName(),
                store.getCity(), store.getAddress());
    }

    public record CreateUserRequest(@NotBlank @Size(max = 120) String name,
                                   @Email @NotBlank @Size(max = 190) String email,
                                   @NotBlank @Size(min = 8, max = 72) String password,
                                   @NotBlank String role, @Size(max = 150) String businessName,
                                   @Size(max = 100) String city, @Size(max = 240) String address) {}
    public record UpdateUserRequest(@NotBlank @Size(max = 120) String name,
                                   @Size(max = 150) String businessName,
                                   @Size(max = 100) String city, @Size(max = 240) String address) {}
    public record UserView(Long id, String name, String email, String role, String businessName,
                           String city, boolean suspended) {}
    public record StoreView(Long id, Long ownerId, String businessName, String city, String address) {}
    public record Dashboard(long accounts, long customers, long merchants, long suspendedAccounts,
                           long stores, long baskets, long reservations, LocalDate from, LocalDate to) {}
}
