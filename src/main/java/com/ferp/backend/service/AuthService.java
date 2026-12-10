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

import java.time.Instant;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;

    public AuthService(
            AuthenticationManager authenticationManager,
            UserRepository userRepository) {

        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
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
}