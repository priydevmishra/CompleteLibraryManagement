package com.example.LibraryManagement.librarymanagement.config;

import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.util.MobileNumber;
import com.example.LibraryManagement.librarymanagement.util.PasswordPolicy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

/**
 * Creates the very first librarian/admin when the database has none, from
 * BOOTSTRAP_ADMIN_* values (local-secrets.properties or environment variables).
 * After that admin logs in (and sets their own password) they create everyone else.
 * Does nothing when an admin already exists or the values are empty.
 */
@Slf4j
@Component
public class BootstrapAdmin implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;
    private final String name;
    private final String mobile;

    public BootstrapAdmin(UserRepository userRepository, PasswordEncoder passwordEncoder,
                          @Value("${library.bootstrap-admin.email:}") String email,
                          @Value("${library.bootstrap-admin.password:}") String password,
                          @Value("${library.bootstrap-admin.name:Librarian}") String name,
                          @Value("${library.bootstrap-admin.mobile:}") String mobile) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.email = email.trim().toLowerCase(Locale.ROOT);
        this.password = password;
        this.name = name;
        this.mobile = mobile;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank() || userRepository.anyAdminExists()) {
            return;
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            log.warn("Bootstrap admin not created: {} already exists as a normal user", email);
            return;
        }
        PasswordPolicy.check(password, email);

        User admin = new User();
        admin.setName(name);
        admin.setEmail(email);
        if (!mobile.isBlank()) {
            admin.setMobileNumber(MobileNumber.normalize(mobile));
        }
        admin.setRoles(Set.of("ROLE_ADMIN", "ROLE_USER"));
        admin.setPassword(passwordEncoder.encode(password));
        admin.setMustChangePassword(true);   // the bootstrap password lives in a config file -> replace it
        userRepository.save(admin);
        log.info("Created the first admin account {} (must change password at first login)", email);
    }
}
