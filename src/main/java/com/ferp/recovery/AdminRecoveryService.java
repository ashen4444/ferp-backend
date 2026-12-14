package com.ferp.recovery;

import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.UserRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class AdminRecoveryService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminRecoveryService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public void resetPassword(
            String username,
            String temporaryPassword) {

        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException(
                    "Administrator username is required");
        }

        if (temporaryPassword == null
                || temporaryPassword.isBlank()
                || temporaryPassword.length() > 5) {

            throw new IllegalArgumentException(
                    "Temporary password must contain 1 to 5 characters");
        }

        User user = userRepository.findByUsername(username)
                .filter(account ->
                        account.getRole() == UserRole.SYSTEM_ADMIN)
                .orElseThrow(() -> new IllegalArgumentException(
                        "System Administrator account not found"));

        if (!user.isActive()) {
            throw new IllegalArgumentException(
                    "System Administrator account is disabled");
        }

        user.setPasswordHash(
                passwordEncoder.encode(temporaryPassword));

        user.setMustChangePassword(true);
        user.setPasswordChangedAt(Instant.now());

        userRepository.saveAndFlush(user);
    }
}