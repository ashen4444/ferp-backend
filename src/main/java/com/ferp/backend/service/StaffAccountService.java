package com.ferp.backend.service;

import com.ferp.backend.dto.StaffAccountResponse;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class StaffAccountService {

    private final UserRepository userRepository;

    public StaffAccountService(
            UserRepository userRepository) {

        this.userRepository = userRepository;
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
}