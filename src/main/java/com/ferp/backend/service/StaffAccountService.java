package com.ferp.backend.service;

import com.ferp.backend.dto.StaffAccountResponse;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ferp.backend.dto.CreateStaffAccountRequest;
import com.ferp.backend.entity.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.ferp.backend.exception.DuplicateUsernameException;
import com.ferp.backend.exception.StaffAccountNotFoundException;
import java.time.Instant;
import com.ferp.backend.dto.ResetStaffPasswordRequest;

import java.util.List;

@Service
public class StaffAccountService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public StaffAccountService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<StaffAccountResponse> getStaffAccounts() {

        return userRepository.findByRoleInOrderByUsernameAsc(
                        List.of(
                                UserRole.SENIOR_STAFF,
                                UserRole.JUNIOR_STAFF
                        )
                ).stream()
                .map(user -> new StaffAccountResponse(
                        user.getId(),
                        user.getUsername(),
                        user.getRole(),
                        user.isActive(),
                        user.isMustChangePassword(),
                        user.getCreatedAt(),
                        user.getActivatedAt(),
                        user.getDisabledAt(),
                        user.getLastLoginAt(),
                        user.getPasswordChangedAt()
                ))
                .toList();
    }

    @Transactional
    public StaffAccountResponse createStaffAccount(
            CreateStaffAccountRequest request) {

        if (request.role() != UserRole.SENIOR_STAFF
                && request.role() != UserRole.JUNIOR_STAFF) {

            throw new IllegalArgumentException(
                    "Only Senior and Junior Staff accounts can be created");
        }

        if (userRepository.existsByUsername(request.username())) {

            throw new DuplicateUsernameException();
        }

        String passwordHash = passwordEncoder.encode(
                request.temporaryPassword());

        User user = new User(
                request.username(),
                passwordHash,
                request.role()
        );

        user.setActive(true);
        user.setMustChangePassword(true);

        User savedUser = userRepository.save(user);

        return new StaffAccountResponse(
                savedUser.getId(),
                savedUser.getUsername(),
                savedUser.getRole(),
                savedUser.isActive(),
                savedUser.isMustChangePassword(),
                savedUser.getCreatedAt(),
                savedUser.getActivatedAt(),
                savedUser.getDisabledAt(),
                savedUser.getLastLoginAt(),
                savedUser.getPasswordChangedAt()
        );
    }

    private User findStaffAccountById(Long id) {

        return userRepository.findById(id)
                .filter(user ->
                        user.getRole() == UserRole.SENIOR_STAFF
                                || user.getRole() == UserRole.JUNIOR_STAFF
                )
                .orElseThrow(StaffAccountNotFoundException::new);
    }

    @Transactional
    public StaffAccountResponse disableStaffAccount(Long id) {

        User user = findStaffAccountById(id);

        if (user.isActive()) {

            user.setActive(false);
            user.setDisabledAt(Instant.now());

            userRepository.save(user);
        }

        return new StaffAccountResponse(
                user.getId(),
                user.getUsername(),
                user.getRole(),
                user.isActive(),
                user.isMustChangePassword(),
                user.getCreatedAt(),
                user.getActivatedAt(),
                user.getDisabledAt(),
                user.getLastLoginAt(),
                user.getPasswordChangedAt()
        );
    }

    @Transactional
    public StaffAccountResponse reactivateStaffAccount(Long id) {

        User user = findStaffAccountById(id);

        if (!user.isActive()) {

            user.setActive(true);

            if (!user.isMustChangePassword()) {
                user.setActivatedAt(Instant.now());
            }

            userRepository.save(user);
        }

        return new StaffAccountResponse(
                user.getId(),
                user.getUsername(),
                user.getRole(),
                user.isActive(),
                user.isMustChangePassword(),
                user.getCreatedAt(),
                user.getActivatedAt(),
                user.getDisabledAt(),
                user.getLastLoginAt(),
                user.getPasswordChangedAt()
        );
    }

    @Transactional
    public StaffAccountResponse resetStaffPassword(
            Long id,
            ResetStaffPasswordRequest request) {

        User user = findStaffAccountById(id);

        if (passwordEncoder.matches(
                request.temporaryPassword(),
                user.getPasswordHash())) {

            throw new IllegalArgumentException(
                    "The selected temporary password cannot be used. Please choose another password.");
        }

        user.setPasswordHash(
                passwordEncoder.encode(request.temporaryPassword())
        );

        user.setMustChangePassword(true);
        user.setPasswordChangedAt(Instant.now());

        userRepository.save(user);

        return new StaffAccountResponse(
                user.getId(),
                user.getUsername(),
                user.getRole(),
                user.isActive(),
                user.isMustChangePassword(),
                user.getCreatedAt(),
                user.getActivatedAt(),
                user.getDisabledAt(),
                user.getLastLoginAt(),
                user.getPasswordChangedAt()
        );
    }
}