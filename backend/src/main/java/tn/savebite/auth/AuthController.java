package tn.savebite.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tn.savebite.api.ApiException;
import tn.savebite.audit.AuditService;
import tn.savebite.security.JwtService;
import tn.savebite.store.StoreProfile;
import tn.savebite.store.StoreRepository;
import tn.savebite.user.CurrentUser;
import tn.savebite.user.Role;
import tn.savebite.user.UserAccount;
import tn.savebite.user.UserRepository;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final StoreRepository stores;
    private final CurrentUser currentUser;
    private final AuditService audit;

    public AuthController(UserRepository users, PasswordEncoder passwordEncoder,
                          AuthenticationManager authenticationManager, JwtService jwtService,
                          StoreRepository stores, CurrentUser currentUser, AuditService audit) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.stores = stores;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        if (users.findByEmailIgnoreCase(email).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "Cette adresse e-mail est déjà utilisée.");
        }
        Role role;
        try {
            role = Role.valueOf(request.role().toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le rôle doit être CUSTOMER ou MERCHANT.");
        }
        if (role == Role.ADMIN) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La création d'un compte administrateur n'est pas publique.");
        }
        if (role == Role.MERCHANT && (request.businessName() == null || request.businessName().isBlank()
                || request.city() == null || request.city().isBlank())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le nom du commerce et la ville sont requis.");
        }
        UserAccount user = new UserAccount();
        user.setName(request.name().trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(role);
        user.setBusinessName(request.businessName());
        user.setCity(request.city());
        user.setAddress(request.address());
        UserAccount saved = users.save(user);
        if (role == Role.MERCHANT) {
            StoreProfile store = new StoreProfile();
            store.setOwner(saved);
            store.setBusinessName(saved.getBusinessName());
            store.setCity(saved.getCity());
            store.setAddress(saved.getAddress());
            stores.save(store);
        }
        audit.record(saved, "USER_REGISTERED", "USER", saved.getId(), "Role " + role.name());
        return response(saved);
    }

    @PostMapping("/login")
    @Transactional
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        String email = request.email().trim().toLowerCase();
        try {
            authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(email, request.password()));
        } catch (AuthenticationException exception) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Adresse e-mail ou mot de passe incorrect.");
        }
        UserAccount user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Compte introuvable."));
        audit.record(user, "USER_LOGIN", "USER", user.getId(), "Successful login");
        return response(user);
    }

    @GetMapping("/me")
    public UserView me(org.springframework.security.core.Authentication authentication) {
        return userView(currentUser.require(authentication));
    }

    @PutMapping("/profile")
    @Transactional
    public UserView updateProfile(@Valid @RequestBody ProfileRequest request,
                                  org.springframework.security.core.Authentication authentication) {
        UserAccount user = currentUser.require(authentication);
        user.setName(request.name().trim());
        if (user.getRole() == Role.MERCHANT) {
            if (request.businessName() == null || request.businessName().isBlank()
                    || request.city() == null || request.city().isBlank()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Le nom du commerce et la ville sont requis.");
            }
            user.setBusinessName(request.businessName().trim());
            user.setCity(request.city().trim());
            user.setAddress(request.address() == null ? null : request.address().trim());
            stores.findByOwnerId(user.getId()).ifPresent(store -> {
                store.setBusinessName(user.getBusinessName());
                store.setCity(user.getCity());
                store.setAddress(user.getAddress());
            });
        }
        audit.record(user, "PROFILE_UPDATED", "USER", user.getId(), "Profile details updated");
        return userView(users.save(user));
    }

    private AuthResponse response(UserAccount user) {
        return new AuthResponse(jwtService.issue(user), userView(user));
    }

    private static UserView userView(UserAccount user) {
        return new UserView(user.getId(), user.getName(), user.getEmail(),
                user.getRole().name(), user.getBusinessName(), user.getCity(), user.getAddress());
    }

    public record RegisterRequest(@NotBlank @Size(max = 120) String name,
                                 @Email @NotBlank @Size(max = 190) String email,
                                 @NotBlank @Size(min = 8, max = 72) String password,
                                 @NotBlank String role, String businessName, String city, String address) {}
    public record LoginRequest(@Email @NotBlank String email, @NotBlank String password) {}
    public record ProfileRequest(@NotBlank @Size(max = 120) String name, @Size(max = 150) String businessName,
                                 @Size(max = 100) String city, @Size(max = 240) String address) {}
    public record AuthResponse(String token, UserView user) {}
    public record UserView(Long id, String name, String email, String role, String businessName, String city, String address) {}
}
