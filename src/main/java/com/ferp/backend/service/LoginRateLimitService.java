package com.ferp.backend.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class LoginRateLimitService {

    private final Cache<String, AtomicInteger> usernameFailedAttempts;
    private final Cache<String, AtomicInteger> ipAttempts;

    private final int maxFailedAttemptsPerUsername;
    private final int maxAttemptsPerIp;

    public LoginRateLimitService(
            @Value("${app.security.login.max-failed-attempts-per-username}")
            int maxFailedAttemptsPerUsername,

            @Value("${app.security.login.max-attempts-per-ip}")
            int maxAttemptsPerIp,

            @Value("${app.security.login.time-window}")
            String timeWindow) {

        this.maxFailedAttemptsPerUsername =
                maxFailedAttemptsPerUsername;

        this.maxAttemptsPerIp = maxAttemptsPerIp;

        Duration duration =
                DurationStyle.detectAndParse(timeWindow);

        if (maxFailedAttemptsPerUsername < 1
                || maxAttemptsPerIp < 1
                || duration.isZero()
                || duration.isNegative()) {

            throw new IllegalArgumentException(
                    "Invalid login rate limiting configuration");
        }

        this.usernameFailedAttempts = Caffeine.newBuilder()
                .expireAfterWrite(duration)
                .maximumSize(10_000)
                .build();

        this.ipAttempts = Caffeine.newBuilder()
                .expireAfterWrite(duration)
                .maximumSize(10_000)
                .build();
    }

    public boolean isLoginAllowed(
            String username, String ipAddress) {

        AtomicInteger ipCounter = ipAttempts.get(
                ipAddress, ignored -> new AtomicInteger(0));

        int previousIpCount = ipCounter.getAndUpdate(
                count -> count < maxAttemptsPerIp
                        ? count + 1
                        : count);

        if (previousIpCount >= maxAttemptsPerIp) {

            return false;
        }

        AtomicInteger failedCounter =
                usernameFailedAttempts.getIfPresent(username);

        return failedCounter == null
                || failedCounter.get() < maxFailedAttemptsPerUsername;
    }

    public void recordFailedAttempt(String username) {

        AtomicInteger counter = usernameFailedAttempts.get(
                username, ignored -> new AtomicInteger(0));

        counter.getAndUpdate(
                count -> count < maxFailedAttemptsPerUsername
                        ? count + 1
                        : count);
    }

    public void recordSuccessfulLogin(String username) {

        usernameFailedAttempts.invalidate(username);
    }
}