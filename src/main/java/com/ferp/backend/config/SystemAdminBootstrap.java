package com.ferp.backend.config;

import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class SystemAdminBootstrap implements ApplicationRunner {

    private static final Logger logger =
            LoggerFactory.getLogger(SystemAdminBootstrap.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final Environment environment;

    public SystemAdminBootstrap(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            Environment environment) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {

        boolean enabled = Boolean.parseBoolean(
                environment.getProperty(
                        "BOOTSTRAP_ADMIN_ENABLED", "false"
                )
        );

        if (!enabled) {
            return;
        }

        if (userRepository.existsByRole(UserRole.SYSTEM_ADMIN)) {
            logger.info("System Administrator already exists. Bootstrapping skipped.");
            return;
        }

        String username =
                environment.getProperty("BOOTSTRAP_ADMIN_USERNAME");

        String password =
                environment.getProperty("BOOTSTRAP_ADMIN_PASSWORD");

        if (username == null || username.isBlank()
                || username.length() > 100) {
            throw new IllegalStateException(
                    "Invalid bootstrap administrator username."
            );
        }

        if (password == null || password.isBlank()
                || password.length() < 5) {
            throw new IllegalStateException(
                    "Bootstrap administrator password must contain at least 16 characters."
            );
        }

        if (userRepository.existsByUsername(username)) {
            throw new IllegalStateException(
                    "Bootstrap administrator username already exists."
            );
        }

        String passwordHash = passwordEncoder.encode(password);

        User admin = new User(
                username,
                passwordHash,
                UserRole.SYSTEM_ADMIN
        );

        admin.setActive(true);
        admin.setMustChangePassword(true);

        userRepository.saveAndFlush(admin);

        logger.info("System Administrator account created successfully.");
    }
}