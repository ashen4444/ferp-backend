
package com.ferp.backend.controller;

import com.ferp.backend.dto.DegreeProgrammeResponse;
import com.ferp.backend.service.DegreeProgrammeService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class DegreeProgrammeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DegreeProgrammeService service;

    private static final String BASE_URL =
            "/api/degree-programmes";

    private static final String VALID_JSON = """
            {
                "programmeCode": "BS",
                "programmeName": "Biological Science",
                "durationYears": 3,
                "registrationPrefix": "BS"
            }
            """;

    static Stream<Arguments> authorizationCases() {

        String[][] endpoints = {
                {"GET", BASE_URL},
                {"GET", BASE_URL + "/1"},
                {"POST", BASE_URL},
                {"PUT", BASE_URL + "/1"},
                {"DELETE", BASE_URL + "/1"}
        };

        String[] authorities = {
                "ROLE_SENIOR_STAFF",
                "ROLE_JUNIOR_STAFF",
                "ROLE_SYSTEM_ADMIN",
                "ROLE_STUDENT",
                "PASSWORD_CHANGE_REQUIRED",
                "ANONYMOUS"
        };

        return Arrays.stream(endpoints)
                .flatMap(endpoint ->
                        Arrays.stream(authorities)
                                .map(authority -> {

                                    String method = endpoint[0];

                                    int expectedStatus;

                                    if (authority.equals("ANONYMOUS")) {

                                        expectedStatus = 401;

                                    } else if (
                                            authority.equals("ROLE_SENIOR_STAFF")
                                    ) {

                                        expectedStatus = switch (method) {
                                            case "POST" -> 201;
                                            case "DELETE" -> 204;
                                            default -> 200;
                                        };

                                    } else if (
                                            authority.equals("ROLE_JUNIOR_STAFF")
                                                    && method.equals("GET")
                                    ) {

                                        expectedStatus = 200;

                                    } else {

                                        expectedStatus = 403;
                                    }

                                    return Arguments.of(
                                            method,
                                            endpoint[1],
                                            authority,
                                            expectedStatus
                                    );
                                })
                );
    }

    @ParameterizedTest
    @MethodSource("authorizationCases")
    void shouldEnforceRolePermissions(
            String method,
            String endpoint,
            String authority,
            int expectedStatus) throws Exception {

        MockHttpServletRequestBuilder builder =
                request(HttpMethod.valueOf(method), endpoint)
                        .with(csrf());

        if (!authority.equals("ANONYMOUS")) {

            builder.with(
                    user("test-user")
                            .authorities(
                                    new SimpleGrantedAuthority(authority)
                            )
            );
        }

        if (method.equals("POST") || method.equals("PUT")) {

            builder.contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_JSON);
        }

        mockMvc.perform(builder)
                .andExpect(status().is(expectedStatus));

        if (expectedStatus == 401 || expectedStatus == 403) {
            verifyNoInteractions(service);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void shouldRejectWriteRequestsWithoutCsrfToken(
            String method) throws Exception {

        String endpoint = method.equals("POST")
                ? BASE_URL : BASE_URL + "/1";

        MockHttpServletRequestBuilder builder =
                request(HttpMethod.valueOf(method), endpoint)
                        .with(user("senior")
                                .roles("SENIOR_STAFF"));

        if (method.equals("POST") || method.equals("PUT")) {

            builder.contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_JSON);
        }

        mockMvc.perform(builder)
                .andExpect(status().isForbidden());

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturnSearchResults() throws Exception {

        DegreeProgrammeResponse response =
                new DegreeProgrammeResponse(
                        1L,
                        "BS",
                        "Biological Science",
                        (short) 3,
                        "BS",
                        null,
                        null
                );

        when(service.getProgrammes("biological"))
                .thenReturn(List.of(response));

        mockMvc.perform(
                        get(BASE_URL)
                                .param("search", "biological")
                                .with(user("junior")
                                        .roles("JUNIOR_STAFF"))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].programmeCode")
                        .value("BS"))
                .andExpect(jsonPath("$[0].programmeName")
                        .value("Biological Science"));

        verify(service).getProgrammes("biological");
    }

    @Test
    void shouldReturnDuplicateConflictMessage() throws Exception {

        when(service.createProgramme(any()))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Programme code already exists"
                ));

        mockMvc.perform(
                        post(BASE_URL)
                                .with(user("senior")
                                        .roles("SENIOR_STAFF"))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(VALID_JSON)
                )
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Programme code already exists"));
    }
}
