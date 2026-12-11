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
}
