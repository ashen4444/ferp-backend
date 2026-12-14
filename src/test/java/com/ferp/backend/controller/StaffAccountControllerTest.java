package com.ferp.backend.controller;

import com.ferp.backend.config.SecurityConfig;
import com.ferp.backend.service.StaffAccountService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

import com.ferp.backend.dto.CreateStaffAccountRequest;
import com.ferp.backend.dto.StaffAccountResponse;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.exception.DuplicateUsernameException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import com.ferp.backend.exception.StaffAccountNotFoundException;
import com.ferp.backend.service.SessionRevocationService;

import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import com.ferp.backend.dto.ResetStaffPasswordRequest;

@WebMvcTest(StaffAccountController.class)
@Import(SecurityConfig.class)
class StaffAccountControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StaffAccountService staffAccountService;

    @MockitoBean
    private SessionRevocationService sessionRevocationService;

    @Test
    void shouldRejectUnauthenticatedUser() throws Exception {

        mockMvc.perform(get("/api/admin/staff"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldAllowSystemAdministrator() throws Exception {

        when(staffAccountService.getStaffAccounts())
                .thenReturn(List.of());

        mockMvc.perform(get("/api/admin/staff"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    @WithMockUser(roles = "SENIOR_STAFF")
    void shouldRejectSeniorStaff() throws Exception {

        mockMvc.perform(get("/api/admin/staff"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "JUNIOR_STAFF")
    void shouldRejectJuniorStaff() throws Exception {

        mockMvc.perform(get("/api/admin/staff"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "STUDENT")
    void shouldRejectStudent() throws Exception {

        mockMvc.perform(get("/api/admin/staff"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "PASSWORD_CHANGE_REQUIRED")
    void shouldRejectUserRequiringPasswordChange() throws Exception {

        mockMvc.perform(get("/api/admin/staff"))
                .andExpect(status().isForbidden());
    }

    private MockHttpServletRequestBuilder createStaffRequest() {

        return post("/api/admin/staff")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "username": "teststaff",
                        "role": "JUNIOR_STAFF",
                        "temporaryPassword": "abc12"
                    }
                    """);
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldAllowSystemAdministratorToCreateStaff()
            throws Exception {

        StaffAccountResponse response =
                new StaffAccountResponse(
                        2L,
                        "teststaff",
                        UserRole.JUNIOR_STAFF,
                        true,
                        true,
                        Instant.now(),
                        null,
                        null,
                        null,
                        null
                );

        when(staffAccountService.createStaffAccount(
                any(CreateStaffAccountRequest.class)))
                .thenReturn(response);

        mockMvc.perform(createStaffRequest().with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("teststaff"))
                .andExpect(jsonPath("$.role").value("JUNIOR_STAFF"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.temporaryPassword").doesNotExist());
    }

    @Test
    void shouldRejectUnauthenticatedStaffCreation()
            throws Exception {

        mockMvc.perform(createStaffRequest().with(csrf()))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(staffAccountService);
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldRejectStaffCreationWithoutCsrf()
            throws Exception {

        mockMvc.perform(createStaffRequest())
                .andExpect(status().isForbidden());

        verifyNoInteractions(staffAccountService);
    }

    @Test
    @WithMockUser(roles = "SENIOR_STAFF")
    void shouldPreventSeniorStaffFromCreatingAccounts()
            throws Exception {

        mockMvc.perform(createStaffRequest().with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(staffAccountService);
    }

    @Test
    @WithMockUser(roles = "JUNIOR_STAFF")
    void shouldPreventJuniorStaffFromCreatingAccounts()
            throws Exception {

        mockMvc.perform(createStaffRequest().with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(staffAccountService);
    }

    @Test
    @WithMockUser(roles = "STUDENT")
    void shouldPreventStudentFromCreatingAccounts()
            throws Exception {

        mockMvc.perform(createStaffRequest().with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(staffAccountService);
    }

    @Test
    @WithMockUser(authorities = "PASSWORD_CHANGE_REQUIRED")
    void shouldRejectStaffCreationBeforeMandatoryPasswordChange()
            throws Exception {

        mockMvc.perform(createStaffRequest().with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(staffAccountService);
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldRejectInvalidStaffAccountDetails()
            throws Exception {

        mockMvc.perform(post("/api/admin/staff")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "username": "",
                                "role": "JUNIOR_STAFF",
                                "temporaryPassword": "abc12"
                            }
                            """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(staffAccountService);
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldReturnConflictForDuplicateUsername()
            throws Exception {

        when(staffAccountService.createStaffAccount(
                any(CreateStaffAccountRequest.class)))
                .thenThrow(new DuplicateUsernameException());

        mockMvc.perform(createStaffRequest().with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Username already exists"));
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldReturnBadRequestForInvalidAccountRole()
            throws Exception {

        when(staffAccountService.createStaffAccount(
                any(CreateStaffAccountRequest.class)))
                .thenThrow(new IllegalArgumentException());

        mockMvc.perform(post("/api/admin/staff")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "username": "teststudent",
                                "role": "STUDENT",
                                "temporaryPassword": "abc12"
                            }
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Invalid staff account details"));
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldReturnConflictForDatabaseConstraintViolation()
            throws Exception {

        when(staffAccountService.createStaffAccount(
                any(CreateStaffAccountRequest.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "Database constraint violation"));

        mockMvc.perform(createStaffRequest().with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Account creation conflicts with existing data"));
    }


    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldAllowSystemAdministratorToDisableStaff()
            throws Exception {

        StaffAccountResponse response =
                new StaffAccountResponse(
                        2L,
                        "staff001",
                        UserRole.JUNIOR_STAFF,
                        false,
                        false,
                        Instant.now(),
                        Instant.now(),
                        Instant.now(),
                        null,
                        null
                );

        when(staffAccountService.disableStaffAccount(2L))
                .thenReturn(response);

        mockMvc.perform(
                        patch("/api/admin/staff/2/disable")
                                .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("staff001"))
                .andExpect(jsonPath("$.active").value(false));

        verify(sessionRevocationService)
                .revokeAllSessions("staff001");
    }

    @Test
    void shouldRejectUnauthenticatedStaffDisabling()
            throws Exception {

        mockMvc.perform(
                        patch("/api/admin/staff/2/disable")
                                .with(csrf()))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(
                staffAccountService,
                sessionRevocationService);
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldRejectStaffDisablingWithoutCsrf()
            throws Exception {

        mockMvc.perform(
                        patch("/api/admin/staff/2/disable"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(
                staffAccountService,
                sessionRevocationService);
    }


    @Test
    @WithMockUser(roles = "SENIOR_STAFF")
    void shouldPreventSeniorStaffFromDisablingAccounts()
            throws Exception {

        mockMvc.perform(
                        patch("/api/admin/staff/2/disable")
                                .with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(
                staffAccountService,
                sessionRevocationService);
    }

    @Test
    @WithMockUser(roles = "JUNIOR_STAFF")
    void shouldPreventJuniorStaffFromDisablingAccounts()
            throws Exception {

        mockMvc.perform(
                        patch("/api/admin/staff/2/disable")
                                .with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(
                staffAccountService,
                sessionRevocationService);
    }

    @Test
    @WithMockUser(roles = "STUDENT")
    void shouldPreventStudentFromDisablingAccounts()
            throws Exception {

        mockMvc.perform(
                        patch("/api/admin/staff/2/disable")
                                .with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(
                staffAccountService,
                sessionRevocationService);
    }

    @Test
    @WithMockUser(authorities = "PASSWORD_CHANGE_REQUIRED")
    void shouldRejectStaffDisablingBeforeMandatoryPasswordChange()
            throws Exception {

        mockMvc.perform(
                        patch("/api/admin/staff/2/disable")
                                .with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(
                staffAccountService,
                sessionRevocationService);
    }


    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldReturnNotFoundWhenDisablingInvalidAccount()
            throws Exception {

        when(staffAccountService.disableStaffAccount(99999L))
                .thenThrow(new StaffAccountNotFoundException());

        mockMvc.perform(
                        patch("/api/admin/staff/99999/disable")
                                .with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message")
                        .value("Staff account not found"));

        verifyNoInteractions(sessionRevocationService);
    }


    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldAllowSystemAdministratorToReactivateStaff()
            throws Exception {

        StaffAccountResponse response =
                new StaffAccountResponse(
                        2L,
                        "staff001",
                        UserRole.JUNIOR_STAFF,
                        true,
                        false,
                        Instant.now(),
                        Instant.now(),
                        Instant.now(),
                        null,
                        null
                );

        when(staffAccountService.reactivateStaffAccount(2L))
                .thenReturn(response);

        mockMvc.perform(
                        patch("/api/admin/staff/2/reactivate")
                                .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.username").value("staff001"));

        verifyNoInteractions(sessionRevocationService);
    }

    @Test
    void shouldRejectUnauthenticatedStaffReactivation()
            throws Exception {

        mockMvc.perform(
                        patch("/api/admin/staff/2/reactivate")
                                .with(csrf()))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(staffAccountService);
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldRejectStaffReactivationWithoutCsrf()
            throws Exception {

        mockMvc.perform(
                        patch("/api/admin/staff/2/reactivate"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(staffAccountService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ROLE_SENIOR_STAFF",
            "ROLE_JUNIOR_STAFF",
            "ROLE_STUDENT",
            "PASSWORD_CHANGE_REQUIRED"
    })
    void shouldRejectUnauthorizedStaffReactivation(
            String authority) throws Exception {

        mockMvc.perform(
                        patch("/api/admin/staff/2/reactivate")
                                .with(user("testuser").authorities(
                                        new SimpleGrantedAuthority(authority)))
                                .with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(staffAccountService);
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldReturnNotFoundWhenReactivatingInvalidAccount()
            throws Exception {

        when(staffAccountService.reactivateStaffAccount(99999L))
                .thenThrow(new StaffAccountNotFoundException());

        mockMvc.perform(
                        patch("/api/admin/staff/99999/reactivate")
                                .with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message")
                        .value("Staff account not found"));

        verifyNoInteractions(sessionRevocationService);
    }

    private MockHttpServletRequestBuilder resetPasswordRequest(
            long id) {

        return post("/api/admin/staff/" + id + "/reset-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "temporaryPassword": "tmp12"
                    }
                    """);
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldAllowSystemAdministratorToResetStaffPassword()
            throws Exception {

        StaffAccountResponse response =
                new StaffAccountResponse(
                        2L,
                        "staff001",
                        UserRole.JUNIOR_STAFF,
                        true,
                        true,
                        Instant.now(),
                        Instant.now(),
                        null,
                        null,
                        Instant.now()
                );

        when(staffAccountService.resetStaffPassword(
                2L,
                new ResetStaffPasswordRequest("tmp12")))
                .thenReturn(response);

        mockMvc.perform(
                        resetPasswordRequest(2L).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("staff001"))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        verify(sessionRevocationService)
                .revokeAllSessions("staff001");
    }

    @Test
    void shouldRejectUnauthenticatedPasswordReset()
            throws Exception {

        mockMvc.perform(
                        resetPasswordRequest(2L).with(csrf()))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(
                staffAccountService,
                sessionRevocationService);
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldRejectPasswordResetWithoutCsrf()
            throws Exception {

        mockMvc.perform(resetPasswordRequest(2L))
                .andExpect(status().isForbidden());

        verifyNoInteractions(
                staffAccountService,
                sessionRevocationService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ROLE_SENIOR_STAFF",
            "ROLE_JUNIOR_STAFF",
            "ROLE_STUDENT",
            "PASSWORD_CHANGE_REQUIRED"
    })
    void shouldRejectUnauthorizedPasswordReset(
            String authority) throws Exception {

        mockMvc.perform(
                        resetPasswordRequest(2L)
                                .with(user("testuser").authorities(
                                        new SimpleGrantedAuthority(authority)))
                                .with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(
                staffAccountService,
                sessionRevocationService);
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldReturnNotFoundForInvalidPasswordResetAccount()
            throws Exception {

        when(staffAccountService.resetStaffPassword(
                99999L,
                new ResetStaffPasswordRequest("tmp12")))
                .thenThrow(new StaffAccountNotFoundException());

        mockMvc.perform(
                        resetPasswordRequest(99999L).with(csrf()))
                .andExpect(status().isNotFound());

        verifyNoInteractions(sessionRevocationService);
    }

    @Test
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldRejectReuseOfCurrentPassword()
            throws Exception {

        when(staffAccountService.resetStaffPassword(
                2L,
                new ResetStaffPasswordRequest("tmp12")))
                .thenThrow(new IllegalArgumentException());

        mockMvc.perform(
                        resetPasswordRequest(2L).with(csrf()))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(sessionRevocationService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"temporaryPassword\":\"\"}",
            "{\"temporaryPassword\":\" \"}",
            "{\"temporaryPassword\":\"123456\"}"
    })
    @WithMockUser(roles = "SYSTEM_ADMIN")
    void shouldRejectInvalidTemporaryPassword(
            String requestBody) throws Exception {

        mockMvc.perform(
                        post("/api/admin/staff/2/reset-password")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(requestBody))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(
                staffAccountService,
                sessionRevocationService);
    }
}
