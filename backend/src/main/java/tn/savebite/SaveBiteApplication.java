package tn.savebite;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.StringUtils;
import tn.savebite.user.Role;
import tn.savebite.user.UserAccount;
import tn.savebite.user.UserRepository;
import tn.savebite.store.StoreProfile;
import tn.savebite.store.StoreRepository;
import tn.savebite.user.Role;

@SpringBootApplication
public class SaveBiteApplication implements CommandLineRunner {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final StoreRepository stores;

    public SaveBiteApplication(UserRepository users, PasswordEncoder passwordEncoder, StoreRepository stores) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.stores = stores;
    }

    public static void main(String[] args) {
        SpringApplication.run(SaveBiteApplication.class, args);
    }

    @Override
    public void run(String... args) {
        for (UserAccount merchant : users.findAll().stream().filter(user -> user.getRole() == Role.MERCHANT).toList()) {
            stores.findByOwnerId(merchant.getId()).orElseGet(() -> {
                StoreProfile store = new StoreProfile();
                store.setOwner(merchant);
                store.setBusinessName(merchant.getBusinessName());
                store.setCity(merchant.getCity());
                store.setAddress(merchant.getAddress());
                return stores.save(store);
            });
        }
        String email = System.getenv("SAVE_BITE_ADMIN_EMAIL");
        String password = System.getenv("SAVE_BITE_ADMIN_PASSWORD");
        if (StringUtils.hasText(email) && StringUtils.hasText(password)
                && users.findByEmailIgnoreCase(email).isEmpty()) {
            UserAccount admin = new UserAccount();
            admin.setName("Administrateur SaveBite");
            admin.setEmail(email.trim().toLowerCase());
            admin.setPasswordHash(passwordEncoder.encode(password));
            admin.setRole(Role.ADMIN);
            users.save(admin);
        }
    }
}
