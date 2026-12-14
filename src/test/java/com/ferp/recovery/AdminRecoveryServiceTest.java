package com.ferp.recovery;

import com.ferp.backend.config.PasswordConfig;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminRecoveryServiceTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private AdminRecoveryService recoveryService;

    @BeforeEach
    void setUp() {

        userRepository = mock(UserRepository.class);

        passwordEncoder =
                new PasswordConfig().passwordEncoder();

        recoveryService = new AdminRecoveryService(
                userRepository,
                passwordEncoder
        );
    }

    @Test
    void shouldResetSystemAdministratorPassword() {

        User user = new User(
                "sysadmin",
                passwordEncoder.encode("old12"),
                UserRole.SYSTEM_ADMIN
        );

        Instant activatedAt =
                Instant.parse("2026-12-01T10:00:00Z");

        user.setActive(true);
        user.setMustChangePassword(false);
        user.setActivatedAt(activatedAt);
        user.setPasswordChangedAt(activatedAt);

        when(userRepository.findByUsername("sysadmin"))
                .thenReturn(Optional.of(user));

        recoveryService.resetPassword("sysadmin", "rec12");

        assertTrue(passwordEncoder.matches(
                "rec12", user.getPasswordHash()));

        assertFalse(passwordEncoder.matches(
                "old12", user.getPasswordHash()));

        assertTrue(user.isMustChangePassword());
        assertTrue(user.isActive());

        assertEquals(activatedAt, user.getActivatedAt());

        assertTrue(user.getPasswordChangedAt()
                .isAfter(activatedAt));

        verify(userRepository).saveAndFlush(user);
    }

    @Test
    void shouldRejectNonexistentAdministrator() {

        when(userRepository.findByUsername("unknown"))
                .thenReturn(Optional.empty());

        assertThrows(
                IllegalArgumentException.class,
                () -> recoveryService.resetPassword(
                        "unknown", "rec12")
        );

        verify(userRepository, never())
                .saveAndFlush(any(User.class));
    }

    @ParameterizedTest
    @EnumSource(
            value = UserRole.class,
            names = {
                    "SENIOR_STAFF",
                    "JUNIOR_STAFF",
                    "STUDENT"
            }
    )
    void shouldRejectNonAdministratorAccount(UserRole role) {

        User user = new User(
                "testuser",
                "testPasswordHash",
                role
        );

        user.setActive(true);

        when(userRepository.findByUsername("testuser"))
                .thenReturn(Optional.of(user));

        assertThrows(
                IllegalArgumentException.class,
                () -> recoveryService.resetPassword(
                        "testuser", "rec12")
        );

        verify(userRepository, never())
                .saveAndFlush(any(User.class));
    }

    @Test
    void shouldRejectDisabledAdministrator() {

        User user = new User(
                "sysadmin",
                "testPasswordHash",
                UserRole.SYSTEM_ADMIN
        );

        user.setActive(false);

        when(userRepository.findByUsername("sysadmin"))
                .thenReturn(Optional.of(user));

        assertThrows(
                IllegalArgumentException.class,
                () -> recoveryService.resetPassword(
                        "sysadmin", "rec12")
        );

        assertFalse(user.isActive());

        verify(userRepository, never())
                .saveAndFlush(any(User.class));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void shouldRejectInvalidUsername(String username) {

        assertThrows(
                IllegalArgumentException.class,
                () -> recoveryService.resetPassword(
                        username, "rec12")
        );

        verifyNoInteractions(userRepository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "123456"})
    void shouldRejectInvalidTemporaryPassword(
            String password) {

        assertThrows(
                IllegalArgumentException.class,
                () -> recoveryService.resetPassword(
                        "sysadmin", password)
        );

        verifyNoInteractions(userRepository);
    }
}