package com.ferp.backend.service;

import com.ferp.backend.config.PasswordConfig;
import com.ferp.backend.dto.CreateStaffAccountRequest;
import com.ferp.backend.dto.StaffAccountResponse;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.exception.DuplicateUsernameException;
import com.ferp.backend.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StaffAccountServiceTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private StaffAccountService staffAccountService;

    @BeforeEach
    void setUp() {

        userRepository = mock(UserRepository.class);

        passwordEncoder =
                new PasswordConfig().passwordEncoder();

        staffAccountService = new StaffAccountService(
                userRepository,
                passwordEncoder
        );
    }

    @Test
    void shouldCreateJuniorStaffAccount() {

        verifySuccessfulAccountCreation(
                UserRole.JUNIOR_STAFF);
    }

    @Test
    void shouldCreateSeniorStaffAccount() {

        verifySuccessfulAccountCreation(
                UserRole.SENIOR_STAFF);
    }

    private void verifySuccessfulAccountCreation(
            UserRole role) {

        CreateStaffAccountRequest request =
                new CreateStaffAccountRequest(
                        "teststaff",
                        role,
                        "abc12"
                );

        when(userRepository.existsByUsername("teststaff"))
                .thenReturn(false);

        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));

        StaffAccountResponse response =
                staffAccountService.createStaffAccount(request);

        ArgumentCaptor<User> userCaptor =
                ArgumentCaptor.forClass(User.class);

        verify(userRepository).save(userCaptor.capture());

        User savedUser = userCaptor.getValue();

        assertEquals("teststaff", savedUser.getUsername());
        assertEquals(role, savedUser.getRole());

        assertTrue(savedUser.isActive());
        assertTrue(savedUser.isMustChangePassword());

        assertNotNull(savedUser.getCreatedAt());
        assertNull(savedUser.getActivatedAt());
        assertNull(savedUser.getDisabledAt());
        assertNull(savedUser.getLastLoginAt());
        assertNull(savedUser.getPasswordChangedAt());

        assertNotEquals("abc12", savedUser.getPasswordHash());

        assertTrue(savedUser.getPasswordHash()
                .startsWith("$argon2id$"));

        assertTrue(passwordEncoder.matches(
                "abc12",
                savedUser.getPasswordHash()
        ));

        assertEquals("teststaff", response.username());
        assertEquals(role, response.role());
        assertTrue(response.active());
        assertTrue(response.mustChangePassword());
    }

    @Test
    void shouldRejectDuplicateUsername() {

        CreateStaffAccountRequest request =
                new CreateStaffAccountRequest(
                        "existingstaff",
                        UserRole.JUNIOR_STAFF,
                        "abc12"
                );

        when(userRepository.existsByUsername("existingstaff"))
                .thenReturn(true);

        assertThrows(
                DuplicateUsernameException.class,
                () -> staffAccountService.createStaffAccount(request)
        );

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectSystemAdministratorCreation() {

        CreateStaffAccountRequest request =
                new CreateStaffAccountRequest(
                        "testadmin",
                        UserRole.SYSTEM_ADMIN,
                        "abc12"
                );

        assertThrows(
                IllegalArgumentException.class,
                () -> staffAccountService.createStaffAccount(request)
        );

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectStudentAccountCreation() {

        CreateStaffAccountRequest request =
                new CreateStaffAccountRequest(
                        "teststudent",
                        UserRole.STUDENT,
                        "abc12"
                );

        assertThrows(
                IllegalArgumentException.class,
                () -> staffAccountService.createStaffAccount(request)
        );

        verify(userRepository, never()).save(any(User.class));
    }
}
