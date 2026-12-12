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

@WebMvcTest(StaffAccountController.class)
@Import(SecurityConfig.class)
class StaffAccountControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StaffAccountService staffAccountService;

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
}
