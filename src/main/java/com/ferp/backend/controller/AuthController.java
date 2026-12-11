package com.ferp.backend.controller;

import com.ferp.backend.dto.LoginRequest;
import com.ferp.backend.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import com.ferp.backend.dto.ChangePasswordRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;

import com.ferp.backend.service.SessionRevocationService;
import com.ferp.backend.service.LoginRateLimitService;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final SecurityContextRepository securityContextRepository;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final SessionRevocationService sessionRevocationService;
    private final LoginRateLimitService loginRateLimitService;

    public AuthController(
            AuthService authService,
            SecurityContextRepository securityContextRepository,
            SessionAuthenticationStrategy sessionAuthenticationStrategy,
            SessionRevocationService sessionRevocationService,
            LoginRateLimitService loginRateLimitService) {

        this.authService = authService;
        this.securityContextRepository = securityContextRepository;
        this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
        this.sessionRevocationService = sessionRevocationService;
        this.loginRateLimitService = loginRateLimitService;
    }

    @GetMapping("/csrf")
    public CsrfToken csrf(CsrfToken csrfToken) {
        return csrfToken;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @Valid @RequestBody LoginRequest loginRequest,
            HttpServletRequest request,
            HttpServletResponse response) {

        String username = loginRequest.username();
        String ipAddress = request.getRemoteAddr();

        if (!loginRateLimitService.isLoginAllowed(
                username, ipAddress)) {

            return ResponseEntity
                    .status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of(
                            "message",
                            "Too many login attempts. Please try again later."
                    ));
        }

        try {

            AuthService.LoginResult result =
                    authService.login(loginRequest);

            sessionAuthenticationStrategy.onAuthentication(
                    result.authentication(), request, response);

            SecurityContext context =
                    SecurityContextHolder.createEmptyContext();

            context.setAuthentication(result.authentication());

            SecurityContextHolder.setContext(context);

            securityContextRepository.saveContext(
                    context, request, response);

            loginRateLimitService.recordSuccessfulLogin(username);

            return ResponseEntity.ok(result.response());

        } catch (BadCredentialsException | AccountStatusException exception) {

            loginRateLimitService.recordFailedAttempt(username);

            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of(
                            "message", "Invalid username or password"
                    ));
        }
    }

    @GetMapping("/me")
    public Map<String, String> currentUser(
            Authentication authentication) {

        return Map.of(
                "username", authentication.getName()
        );
    }

    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(
            @Valid @RequestBody ChangePasswordRequest passwordRequest,
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {

        try {

            authService.changePassword(
                    authentication.getName(),
                    passwordRequest
            );

            sessionRevocationService.revokeAllSessions(
                    authentication.getName()
            );

            SecurityContextLogoutHandler logoutHandler =
                    new SecurityContextLogoutHandler();

            logoutHandler.setSecurityContextRepository(
                    securityContextRepository
            );

            logoutHandler.logout(
                    request,
                    response,
                    authentication
            );

            new CookieClearingLogoutHandler("JSESSIONID")
                    .logout(request, response, authentication);

            return ResponseEntity.ok(Map.of(
                    "message",
                    "Password changed successfully. Please log in again."
            ));

        } catch (BadCredentialsException exception) {

            return ResponseEntity.badRequest().body(Map.of(
                    "message", "Current password is incorrect"
            ));

        } catch (IllegalArgumentException exception) {

            return ResponseEntity.badRequest().body(Map.of(
                    "message",
                    "New password must be different from the current password"
            ));

        } catch (AccessDeniedException exception) {

            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of(
                            "message", "Access denied"
                    ));
        }
    }
}