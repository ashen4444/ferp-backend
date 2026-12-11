package com.ferp.backend.service;

import com.ferp.backend.config.PasswordConfig;
import com.ferp.backend.dto.ChangePasswordRequest;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthServiceTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private AuthService authService;
    private User user;

    @BeforeEach
    void setUp() {

        userRepository = mock(UserRepository.class);

        AuthenticationManager authenticationManager =
                mock(AuthenticationManager.class);

        passwordEncoder =
                new PasswordConfig().passwordEncoder();

        authService = new AuthService(
                authenticationManager,
                userRepository,
                passwordEncoder
        );

        user = new User(
                "testadmin",
                passwordEncoder.encode("abc12"),
                UserRole.SYSTEM_ADMIN
        );

        user.setActive(true);
        user.setMustChangePassword(true);

        when(userRepository.findByUsername("testadmin"))
                .thenReturn(Optional.of(user));
    }

    @Test
    void shouldSuccessfullyChangeTemporaryPassword() {

        ChangePasswordRequest request =
                new ChangePasswordRequest("abc12", "xyz34");

        authService.changePassword("testadmin", request);

        assertTrue(passwordEncoder.matches(
                "xyz34", user.getPasswordHash()));

        assertFalse(passwordEncoder.matches(
                "abc12", user.getPasswordHash()));

        assertFalse(user.isMustChangePassword());

        assertNotNull(user.getActivatedAt());
        assertNotNull(user.getPasswordChangedAt());

        assertEquals(
                user.getActivatedAt(),
                user.getPasswordChangedAt()
        );

        verify(userRepository).save(user);
    }

    @Test
    void shouldRejectIncorrectCurrentPassword() {

        String originalHash = user.getPasswordHash();

        ChangePasswordRequest request =
                new ChangePasswordRequest("wrong", "xyz34");

        assertThrows(BadCredentialsException.class, () ->
                authService.changePassword("testadmin", request));

        assertEquals(originalHash, user.getPasswordHash());
        assertTrue(user.isMustChangePassword());
        assertNull(user.getActivatedAt());
        assertNull(user.getPasswordChangedAt());

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectReuseOfCurrentPassword() {

        String originalHash = user.getPasswordHash();

        ChangePasswordRequest request =
                new ChangePasswordRequest("abc12", "abc12");

        assertThrows(IllegalArgumentException.class, () ->
                authService.changePassword("testadmin", request));

        assertEquals(originalHash, user.getPasswordHash());
        assertTrue(user.isMustChangePassword());

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectPasswordChangeForDisabledAccount() {

        user.setActive(false);

        ChangePasswordRequest request =
                new ChangePasswordRequest("abc12", "xyz34");

        assertThrows(AccessDeniedException.class, () ->
                authService.changePassword("testadmin", request));

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void shouldPreserveOriginalActivationTimestamp() {

        Instant originalActivation =
                Instant.parse("2026-01-01T10:00:00Z");

        user.setActivatedAt(originalActivation);
        user.setMustChangePassword(false);

        ChangePasswordRequest request =
                new ChangePasswordRequest("abc12", "xyz34");

        authService.changePassword("testadmin", request);

        assertEquals(
                originalActivation,
                user.getActivatedAt()
        );

        assertNotNull(user.getPasswordChangedAt());

        assertTrue(passwordEncoder.matches(
                "xyz34", user.getPasswordHash()));

        verify(userRepository).save(user);
    }
}
