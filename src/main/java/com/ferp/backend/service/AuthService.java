package com.ferp.backend.service;

import com.ferp.backend.dto.LoginRequest;
import com.ferp.backend.dto.LoginResponse;
import com.ferp.backend.entity.User;
import com.ferp.backend.repository.UserRepository;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ferp.backend.dto.ChangePasswordRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.access.AccessDeniedException;

import java.time.Instant;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthService(
            AuthenticationManager authenticationManager,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {

        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public LoginResult login(LoginRequest request) {

        Authentication authentication =
                authenticationManager.authenticate(
                        UsernamePasswordAuthenticationToken.unauthenticated(
                                request.username(),
                                request.password()
                        )
                );

        User user = userRepository
                .findByUsername(authentication.getName())
                .orElseThrow(() ->
                        new BadCredentialsException("Invalid credentials"));

        if (!user.isActive()) {
            throw new BadCredentialsException("Invalid credentials");
        }

        user.setLastLoginAt(Instant.now());

        userRepository.save(user);

        LoginResponse response = new LoginResponse(
                user.getUsername(),
                user.getRole(),
                user.isMustChangePassword()
        );

        return new LoginResult(authentication, response);
    }

    public record LoginResult(
            Authentication authentication,
            LoginResponse response
    ) {
    }


    @Transactional
    public void changePassword(
            String username,
            ChangePasswordRequest request) {

        User user = userRepository.findByUsername(username)
                .orElseThrow(() ->
                        new BadCredentialsException("User not found"));

        if (!user.isActive()) {
            throw new AccessDeniedException("Account is disabled");
        }

        if (!passwordEncoder.matches(
                request.currentPassword(),
                user.getPasswordHash())) {

            throw new BadCredentialsException(
                    "Current password is incorrect");
        }

        if (passwordEncoder.matches(
                request.newPassword(),
                user.getPasswordHash())) {

            throw new IllegalArgumentException(
                    "New password must be different from the current password");
        }

        Instant now = Instant.now();

        user.setPasswordHash(
                passwordEncoder.encode(request.newPassword())
        );

        if (user.isMustChangePassword()
                && user.getActivatedAt() == null) {

            user.setActivatedAt(now);
        }

        user.setMustChangePassword(false);
        user.setPasswordChangedAt(now);

        userRepository.save(user);
    }
}