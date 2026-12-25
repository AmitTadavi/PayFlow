package com.payflow.config;

import com.payflow.entity.Role;
import com.payflow.entity.User;
import com.payflow.repository.UserRepository;
import com.payflow.service.WalletService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/**
 * Optionally seeds a single ADMIN user from environment variables.
 * Disabled by default; never contains hardcoded credentials.
 */
@Component
public class AdminUserInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminUserInitializer.class);

    private final UserRepository userRepository;
    private final WalletService walletService;
    private final PasswordEncoder passwordEncoder;
    private final boolean enabled;
    private final String adminEmail;
    private final String adminPassword;

    public AdminUserInitializer(
            UserRepository userRepository,
            WalletService walletService,
            PasswordEncoder passwordEncoder,
            @Value("${payflow.seed.admin-enabled:false}") boolean enabled,
            @Value("${payflow.seed.admin-email:admin@payflow.local}") String adminEmail,
            @Value("${payflow.seed.admin-password:}") String adminPassword) {
        this.userRepository = userRepository;
        this.walletService = walletService;
        this.passwordEncoder = passwordEncoder;
        this.enabled = enabled;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        if (adminPassword == null || adminPassword.length() < 8) {
            log.warn("PAYFLOW_SEED_ADMIN_ENABLED is true but PAYFLOW_ADMIN_PASSWORD is missing or shorter than 8 chars. Skipping admin seed.");
            return;
        }
        String normalizedEmail = adminEmail.trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            return;
        }
        User admin = new User(
                "PayFlow Admin",
                normalizedEmail,
                passwordEncoder.encode(adminPassword),
                Role.ADMIN
        );
        User saved = userRepository.save(admin);
        walletService.createUserWallet(saved);
        log.info("Seeded initial ADMIN account: {}", normalizedEmail);
    }
}
