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

import com.ferp.backend.exception.StaffAccountNotFoundException;
import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.ferp.backend.dto.ResetStaffPasswordRequest;
import org.junit.jupiter.params.provider.ValueSource;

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

    @Test
    void shouldDisableActiveJuniorStaffAccount() {

        User user = new User(
                "staff001",
                "testPasswordHash",
                UserRole.JUNIOR_STAFF
        );

        Instant activatedAt = Instant.now();

        user.setActive(true);
        user.setMustChangePassword(false);
        user.setActivatedAt(activatedAt);

        when(userRepository.findById(2L))
                .thenReturn(Optional.of(user));

        StaffAccountResponse response =
                staffAccountService.disableStaffAccount(2L);

        assertFalse(user.isActive());
        assertNotNull(user.getDisabledAt());

        assertFalse(response.active());
        assertNotNull(response.disabledAt());

        assertEquals(activatedAt, user.getActivatedAt());
        assertFalse(user.isMustChangePassword());
        assertEquals("testPasswordHash", user.getPasswordHash());

        verify(userRepository).save(user);
    }


    @Test
    void shouldDisableActiveSeniorStaffAccount() {

        User user = new User(
                "staff002",
                "testPasswordHash",
                UserRole.SENIOR_STAFF
        );

        user.setActive(true);
        user.setMustChangePassword(true);

        when(userRepository.findById(3L))
                .thenReturn(Optional.of(user));

        StaffAccountResponse response =
                staffAccountService.disableStaffAccount(3L);

        assertFalse(response.active());
        assertNotNull(response.disabledAt());

        assertTrue(user.isMustChangePassword());
        assertNull(user.getActivatedAt());

        verify(userRepository).save(user);
    }

    @Test
    void shouldPreserveExistingDisabledTimestamp() {

        User user = new User(
                "staff001",
                "testPasswordHash",
                UserRole.JUNIOR_STAFF
        );

        Instant originalDisabledAt =
                Instant.parse("2026-12-01T10:00:00Z");

        user.setActive(false);
        user.setDisabledAt(originalDisabledAt);

        when(userRepository.findById(2L))
                .thenReturn(Optional.of(user));

        StaffAccountResponse response =
                staffAccountService.disableStaffAccount(2L);

        assertFalse(response.active());

        assertEquals(
                originalDisabledAt,
                response.disabledAt()
        );

        verify(userRepository, never()).save(any(User.class));
    }


    @Test
    void shouldRejectDisablingNonexistentAccount() {

        when(userRepository.findById(99999L))
                .thenReturn(Optional.empty());

        assertThrows(
                StaffAccountNotFoundException.class,
                () -> staffAccountService.disableStaffAccount(99999L)
        );

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectDisablingSystemAdministrator() {

        User user = new User(
                "sysadmin",
                "testPasswordHash",
                UserRole.SYSTEM_ADMIN
        );

        user.setActive(true);

        when(userRepository.findById(1L))
                .thenReturn(Optional.of(user));

        assertThrows(
                StaffAccountNotFoundException.class,
                () -> staffAccountService.disableStaffAccount(1L)
        );

        assertTrue(user.isActive());
        assertNull(user.getDisabledAt());

        verify(userRepository, never()).save(any(User.class));
    }


    @Test
    void shouldRejectDisablingStudentAccount() {

        User user = new User(
                "student001",
                "testPasswordHash",
                UserRole.STUDENT
        );

        user.setActive(true);

        when(userRepository.findById(4L))
                .thenReturn(Optional.of(user));

        assertThrows(
                StaffAccountNotFoundException.class,
                () -> staffAccountService.disableStaffAccount(4L)
        );

        assertTrue(user.isActive());
        assertNull(user.getDisabledAt());

        verify(userRepository, never()).save(any(User.class));
    }


    @Test
    void shouldReactivateDisabledStaffAccount() {

        User user = new User(
                "staff001",
                "testPasswordHash",
                UserRole.JUNIOR_STAFF
        );

        Instant previousActivation =
                Instant.parse("2026-12-01T10:00:00Z");

        Instant disabledAt =
                Instant.parse("2026-12-02T10:00:00Z");

        user.setActive(false);
        user.setMustChangePassword(false);
        user.setActivatedAt(previousActivation);
        user.setDisabledAt(disabledAt);

        when(userRepository.findById(2L))
                .thenReturn(Optional.of(user));

        StaffAccountResponse response =
                staffAccountService.reactivateStaffAccount(2L);

        assertTrue(response.active());
        assertFalse(response.mustChangePassword());
        assertTrue(response.activatedAt().isAfter(previousActivation));
        assertEquals(disabledAt, response.disabledAt());
        assertEquals("testPasswordHash", user.getPasswordHash());

        verify(userRepository).save(user);
    }

    @Test
    void shouldReactivateStaffWithPendingPasswordChange() {

        User user = new User(
                "staff002",
                "testPasswordHash",
                UserRole.SENIOR_STAFF
        );

        user.setActive(false);
        user.setMustChangePassword(true);

        when(userRepository.findById(3L))
                .thenReturn(Optional.of(user));

        StaffAccountResponse response =
                staffAccountService.reactivateStaffAccount(3L);

        assertTrue(response.active());
        assertTrue(response.mustChangePassword());
        assertNull(response.activatedAt());

        verify(userRepository).save(user);
    }

    @Test
    void shouldPreserveTimestampWhenAccountAlreadyActive() {

        User user = new User(
                "staff001",
                "testPasswordHash",
                UserRole.JUNIOR_STAFF
        );

        Instant originalActivatedAt =
                Instant.parse("2026-12-01T10:00:00Z");

        user.setActive(true);
        user.setMustChangePassword(false);
        user.setActivatedAt(originalActivatedAt);

        when(userRepository.findById(2L))
                .thenReturn(Optional.of(user));

        StaffAccountResponse response =
                staffAccountService.reactivateStaffAccount(2L);

        assertTrue(response.active());
        assertEquals(originalActivatedAt, response.activatedAt());

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectReactivationOfNonexistentAccount() {

        when(userRepository.findById(99999L))
                .thenReturn(Optional.empty());

        assertThrows(
                StaffAccountNotFoundException.class,
                () -> staffAccountService.reactivateStaffAccount(99999L)
        );

        verify(userRepository, never()).save(any(User.class));
    }

    @ParameterizedTest
    @EnumSource(
            value = UserRole.class,
            names = {"SYSTEM_ADMIN", "STUDENT"}
    )
    void shouldRejectReactivationOfNonStaffAccount(UserRole role) {

        User user = new User(
                "testuser",
                "testPasswordHash",
                role
        );

        user.setActive(false);

        when(userRepository.findById(4L))
                .thenReturn(Optional.of(user));

        assertThrows(
                StaffAccountNotFoundException.class,
                () -> staffAccountService.reactivateStaffAccount(4L)
        );

        assertFalse(user.isActive());

        verify(userRepository, never()).save(any(User.class));
    }


    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldResetStaffPassword(boolean active) {

        String oldHash = passwordEncoder.encode("old12");

        User user = new User(
                "staff001",
                oldHash,
                UserRole.JUNIOR_STAFF
        );

        Instant activatedAt =
                Instant.parse("2026-12-01T10:00:00Z");

        Instant previousPasswordChangedAt =
                Instant.parse("2026-12-02T10:00:00Z");

        user.setActive(active);
        user.setMustChangePassword(false);
        user.setActivatedAt(activatedAt);
        user.setPasswordChangedAt(previousPasswordChangedAt);

        when(userRepository.findById(2L))
                .thenReturn(Optional.of(user));

        StaffAccountResponse response =
                staffAccountService.resetStaffPassword(
                        2L,
                        new ResetStaffPasswordRequest("tmp12")
                );

        assertEquals(active, response.active());
        assertTrue(response.mustChangePassword());

        assertTrue(passwordEncoder.matches(
                "tmp12", user.getPasswordHash()));

        assertFalse(passwordEncoder.matches(
                "old12", user.getPasswordHash()));

        assertEquals(activatedAt, response.activatedAt());

        assertTrue(response.passwordChangedAt()
                .isAfter(previousPasswordChangedAt));

        verify(userRepository).save(user);
    }

    @Test
    void shouldRejectSameTemporaryPassword() {

        String originalHash = passwordEncoder.encode("old12");

        User user = new User(
                "staff001",
                originalHash,
                UserRole.JUNIOR_STAFF
        );

        user.setMustChangePassword(false);

        when(userRepository.findById(2L))
                .thenReturn(Optional.of(user));

        assertThrows(
                IllegalArgumentException.class,
                () -> staffAccountService.resetStaffPassword(
                        2L,
                        new ResetStaffPasswordRequest("old12"))
        );

        assertEquals(originalHash, user.getPasswordHash());
        assertFalse(user.isMustChangePassword());

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectPasswordResetForNonexistentAccount() {

        when(userRepository.findById(99999L))
                .thenReturn(Optional.empty());

        assertThrows(
                StaffAccountNotFoundException.class,
                () -> staffAccountService.resetStaffPassword(
                        99999L,
                        new ResetStaffPasswordRequest("tmp12"))
        );

        verify(userRepository, never()).save(any(User.class));
    }

    @ParameterizedTest
    @EnumSource(
            value = UserRole.class,
            names = {"SYSTEM_ADMIN", "STUDENT"}
    )
    void shouldRejectPasswordResetForNonStaffAccount(
            UserRole role) {

        User user = new User(
                "testuser",
                "testPasswordHash",
                role
        );

        when(userRepository.findById(4L))
                .thenReturn(Optional.of(user));

        assertThrows(
                StaffAccountNotFoundException.class,
                () -> staffAccountService.resetStaffPassword(
                        4L,
                        new ResetStaffPasswordRequest("tmp12"))
        );

        verify(userRepository, never()).save(any(User.class));
    }
}
