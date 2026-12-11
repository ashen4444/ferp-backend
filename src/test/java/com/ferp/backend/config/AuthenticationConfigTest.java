package com.ferp.backend.config;

import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.UserRepository;
import com.ferp.backend.security.CustomUserDetailsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthenticationConfigTest {

    private AuthenticationManager authenticationManager;
    private UserRepository userRepository;
    private User user;

    @BeforeEach
    void setUp() {

        userRepository = mock(UserRepository.class);

        PasswordEncoder passwordEncoder =
                new PasswordConfig().passwordEncoder();

        CustomUserDetailsService userDetailsService =
                new CustomUserDetailsService(userRepository);

        authenticationManager =
                new AuthenticationConfig().authenticationManager(
                        userDetailsService,
                        passwordEncoder
                );

        user = new User(
                "testadmin",
                passwordEncoder.encode("TestPassword123!"),
                UserRole.SYSTEM_ADMIN
        );

        user.setActive(true);

        when(userRepository.findByUsername("testadmin"))
                .thenReturn(Optional.of(user));
    }

    @Test
    void shouldAuthenticateValidCredentials() {

        Authentication authentication =
                authenticationManager.authenticate(
                        new UsernamePasswordAuthenticationToken(
                                "testadmin",
                                "TestPassword123!"
                        )
                );

        assertTrue(authentication.isAuthenticated());
        assertEquals("testadmin", authentication.getName());
    }

    @Test
    void shouldRejectIncorrectPassword() {

        assertThrows(BadCredentialsException.class, () ->
                authenticationManager.authenticate(
                        new UsernamePasswordAuthenticationToken(
                                "testadmin",
                                "WrongPassword"
                        )
                )
        );
    }

    @Test
    void shouldRejectUnknownUsername() {

        when(userRepository.findByUsername("unknown"))
                .thenReturn(Optional.empty());

        assertThrows(BadCredentialsException.class, () ->
                authenticationManager.authenticate(
                        new UsernamePasswordAuthenticationToken(
                                "unknown",
                                "TestPassword123!"
                        )
                )
        );
    }

    @Test
    void shouldRejectDisabledAccount() {

        user.setActive(false);

        assertThrows(DisabledException.class, () ->
                authenticationManager.authenticate(
                        new UsernamePasswordAuthenticationToken(
                                "testadmin",
                                "TestPassword123!"
                        )
                )
        );
    }

    @Test
    void shouldAssignRestrictedAuthorityWhenPasswordChangeRequired() {

        user.setMustChangePassword(true);

        Authentication authentication =
                authenticationManager.authenticate(
                        new UsernamePasswordAuthenticationToken(
                                "testadmin",
                                "TestPassword123!"
                        )
                );

        assertTrue(authentication.isAuthenticated());

        assertTrue(authentication.getAuthorities().stream()
                .anyMatch(authority ->
                        authority.getAuthority()
                                .equals("PASSWORD_CHANGE_REQUIRED")));

        assertFalse(authentication.getAuthorities().stream()
                .anyMatch(authority ->
                        authority.getAuthority()
                                .equals("ROLE_SYSTEM_ADMIN")));
    }


    @Test
    void shouldAssignNormalRoleAfterPasswordChange() {

        user.setMustChangePassword(false);

        Authentication authentication =
                authenticationManager.authenticate(
                        new UsernamePasswordAuthenticationToken(
                                "testadmin",
                                "TestPassword123!"
                        )
                );

        assertTrue(authentication.isAuthenticated());

        assertTrue(authentication.getAuthorities().stream()
                .anyMatch(authority ->
                        authority.getAuthority()
                                .equals("ROLE_SYSTEM_ADMIN")));

        assertFalse(authentication.getAuthorities().stream()
                .anyMatch(authority ->
                        authority.getAuthority()
                                .equals("PASSWORD_CHANGE_REQUIRED")));
    }
}
