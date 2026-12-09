package com.ferp.backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;

class PasswordConfigTest {

    private final PasswordEncoder passwordEncoder =
            new PasswordConfig().passwordEncoder();

    @Test
    void shouldGenerateArgon2idHash() {

        String password = "TestPassword123!";
        String hash = passwordEncoder.encode(password);

        assertNotEquals(password, hash);
        assertTrue(hash.startsWith("$argon2id$"));
    }

    @Test
    void shouldGenerateDifferentHashesForSamePassword() {

        String password = "TestPassword123!";

        String firstHash = passwordEncoder.encode(password);
        String secondHash = passwordEncoder.encode(password);

        assertNotEquals(firstHash, secondHash);
    }

    @Test
    void shouldVerifyCorrectPassword() {

        String password = "TestPassword123!";
        String hash = passwordEncoder.encode(password);

        assertTrue(passwordEncoder.matches(password, hash));
    }

    @Test
    void shouldRejectIncorrectPassword() {

        String hash = passwordEncoder.encode("TestPassword123!");

        assertFalse(passwordEncoder.matches("WrongPassword", hash));
    }
}
