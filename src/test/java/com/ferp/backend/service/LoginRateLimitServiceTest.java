package com.ferp.backend.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LoginRateLimitServiceTest {

    private LoginRateLimitService loginRateLimitService;

    private static final String USERNAME = "testuser";
    private static final String IP_ADDRESS = "192.168.1.10";

    @BeforeEach
    void setUp() {

        loginRateLimitService =
                new LoginRateLimitService(5, 20, "1h");
    }

    @Test
    void shouldAllowFirstLoginAttempt() {

        assertTrue(loginRateLimitService.isLoginAllowed(
                USERNAME, IP_ADDRESS));
    }

    @Test
    void shouldBlockAfterFiveFailedAttempts() {

        for (int i = 0; i < 5; i++) {

            assertTrue(loginRateLimitService.isLoginAllowed(
                    USERNAME, IP_ADDRESS));

            loginRateLimitService.recordFailedAttempt(USERNAME);
        }

        assertFalse(loginRateLimitService.isLoginAllowed(
                USERNAME, IP_ADDRESS));
    }

    @Test
    void shouldResetFailedAttemptsAfterSuccessfulLogin() {

        for (int i = 0; i < 4; i++) {

            assertTrue(loginRateLimitService.isLoginAllowed(
                    USERNAME, IP_ADDRESS));

            loginRateLimitService.recordFailedAttempt(USERNAME);
        }

        assertTrue(loginRateLimitService.isLoginAllowed(
                USERNAME, IP_ADDRESS));

        loginRateLimitService.recordSuccessfulLogin(USERNAME);

        for (int i = 0; i < 5; i++) {

            assertTrue(loginRateLimitService.isLoginAllowed(
                    USERNAME, IP_ADDRESS));

            loginRateLimitService.recordFailedAttempt(USERNAME);
        }

        assertFalse(loginRateLimitService.isLoginAllowed(
                USERNAME, IP_ADDRESS));
    }

    @Test
    void shouldAllowMoreThanFiveSuccessfulLogins() {

        for (int i = 0; i < 10; i++) {

            assertTrue(loginRateLimitService.isLoginAllowed(
                    USERNAME, IP_ADDRESS));

            loginRateLimitService.recordSuccessfulLogin(USERNAME);
        }
    }

    @Test
    void shouldBlockAfterTwentyAttemptsFromSameIp() {

        for (int i = 0; i < 20; i++) {

            String username = "testuser" + i;

            assertTrue(loginRateLimitService.isLoginAllowed(
                    username, IP_ADDRESS));

            loginRateLimitService.recordSuccessfulLogin(username);
        }

        assertFalse(loginRateLimitService.isLoginAllowed(
                "anotherUser", IP_ADDRESS));
    }

    @Test
    void shouldMaintainUsernameRestrictionAcrossDifferentIps() {

        for (int i = 0; i < 5; i++) {

            assertTrue(loginRateLimitService.isLoginAllowed(
                    USERNAME, IP_ADDRESS));

            loginRateLimitService.recordFailedAttempt(USERNAME);
        }

        assertFalse(loginRateLimitService.isLoginAllowed(
                USERNAME, "192.168.1.20"));
    }

    @Test
    void shouldNotBlockOtherUsersFromDifferentIps() {

        for (int i = 0; i < 5; i++) {

            assertTrue(loginRateLimitService.isLoginAllowed(
                    USERNAME, IP_ADDRESS));

            loginRateLimitService.recordFailedAttempt(USERNAME);
        }

        assertTrue(loginRateLimitService.isLoginAllowed(
                "anotherUser", "192.168.1.20"));
    }
}
