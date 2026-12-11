package com.ferp.backend.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import static org.junit.jupiter.api.Assertions.*;

class SessionRevocationServiceTest {

    private SessionRegistry sessionRegistry;
    private SessionRevocationService sessionRevocationService;

    private UserDetails userA;
    private UserDetails userB;

    @BeforeEach
    void setUp() {

        sessionRegistry = new SessionRegistryImpl();

        sessionRevocationService =
                new SessionRevocationService(sessionRegistry);

        userA = User.withUsername("staff001")
                .password("test")
                .roles("JUNIOR_STAFF")
                .build();

        userB = User.withUsername("staff002")
                .password("test")
                .roles("SENIOR_STAFF")
                .build();

        sessionRegistry.registerNewSession("sessionA1", userA);
        sessionRegistry.registerNewSession("sessionA2", userA);
        sessionRegistry.registerNewSession("sessionB1", userB);
    }

    @Test
    void shouldRevokeAllSessionsBelongingToUser() {

        sessionRevocationService.revokeAllSessions("staff001");

        assertTrue(sessionRegistry
                .getSessionInformation("sessionA1").isExpired());

        assertTrue(sessionRegistry
                .getSessionInformation("sessionA2").isExpired());
    }

    @Test
    void shouldNotRevokeOtherUsersSessions() {

        sessionRevocationService.revokeAllSessions("staff001");

        assertFalse(sessionRegistry
                .getSessionInformation("sessionB1").isExpired());
    }

    @Test
    void shouldHandleUserWithoutSessions() {

        assertDoesNotThrow(() ->
                sessionRevocationService.revokeAllSessions("unknownUser")
        );

        assertFalse(sessionRegistry
                .getSessionInformation("sessionA1").isExpired());

        assertFalse(sessionRegistry
                .getSessionInformation("sessionA2").isExpired());

        assertFalse(sessionRegistry
                .getSessionInformation("sessionB1").isExpired());
    }

    @Test
    void shouldHandleAlreadyExpiredSessions() {

        sessionRevocationService.revokeAllSessions("staff001");

        assertDoesNotThrow(() ->
                sessionRevocationService.revokeAllSessions("staff001")
        );

        assertTrue(sessionRegistry
                .getSessionInformation("sessionA1").isExpired());

        assertTrue(sessionRegistry
                .getSessionInformation("sessionA2").isExpired());

        assertFalse(sessionRegistry
                .getSessionInformation("sessionB1").isExpired());
    }
}
