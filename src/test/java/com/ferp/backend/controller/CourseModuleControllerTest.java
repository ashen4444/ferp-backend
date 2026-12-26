package com.ferp.backend.controller;

import com.ferp.backend.config.SecurityConfig;
import com.ferp.backend.dto.CourseModuleResponse;
import com.ferp.backend.service.CourseModuleService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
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

@WebMvcTest(CourseModuleController.class)
@Import(SecurityConfig.class)
class CourseModuleControllerTest {

    private static final String BASE_URL = "/api/course-modules";
    private static final String VALID_JSON = """
            {
              "moduleCode": "COSC 12013",
              "moduleName": "Introduction to Computer Science",
              "yearOfStudy": 1,
              "semester": 2,
              "creditValue": 3
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CourseModuleService service;

    private static CourseModuleResponse response(boolean everAssigned) {
        return new CourseModuleResponse(1L, "COSC 12013",
                "Introduction to Computer Science", (short) 1,
                (short) 2, (short) 3, everAssigned);
    }

    private static Stream<Arguments> authorizationCases() {
        String[][] endpoints = {
                {"GET", BASE_URL},
                {"GET", BASE_URL + "/1"},
                {"POST", BASE_URL},
                {"PUT", BASE_URL + "/1"},
                {"DELETE", BASE_URL + "/1"}
        };
        String[] authorities = {
                "ROLE_SENIOR_STAFF", "ROLE_JUNIOR_STAFF",
                "ROLE_SYSTEM_ADMIN", "ROLE_STUDENT", "ANONYMOUS"
        };
        return Arrays.stream(endpoints).flatMap(endpoint ->
                Arrays.stream(authorities).map(authority -> {
                    String method = endpoint[0];
                    int status;
                    if (authority.equals("ANONYMOUS")) {
                        status = 401;
                    } else if (authority.equals("ROLE_SENIOR_STAFF")) {
                        status = switch (method) {
                            case "POST" -> 201;
                            case "DELETE" -> 204;
                            default -> 200;
                        };
                    } else if (authority.equals("ROLE_JUNIOR_STAFF")
                            && method.equals("GET")) {
                        status = 200;
                    } else {
                        status = 403;
                    }
                    return Arguments.of(method, endpoint[1], authority, status);
                }));
    }

    @ParameterizedTest
    @MethodSource("authorizationCases")
    void enforcesPermissions(String method, String path, String authority,
                             int expectedStatus) throws Exception {
        MockHttpServletRequestBuilder builder = request(HttpMethod.valueOf(method), path)
                .with(csrf());
        if (!authority.equals("ANONYMOUS")) {
            builder.with(user("staff").authorities(new SimpleGrantedAuthority(authority)));
        }
        if (method.equals("POST") || method.equals("PUT")) {
            builder.contentType(MediaType.APPLICATION_JSON).content(VALID_JSON);
        }

        mockMvc.perform(builder).andExpect(status().is(expectedStatus));
        if (expectedStatus == 401 || expectedStatus == 403) {
            verifyNoInteractions(service);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void rejectsWritesWithoutCsrf(String method) throws Exception {
        String path = method.equals("POST") ? BASE_URL : BASE_URL + "/1";
        MockHttpServletRequestBuilder builder = request(HttpMethod.valueOf(method), path)
                .with(user("senior").roles("SENIOR_STAFF"));
        if (method.equals("POST") || method.equals("PUT")) {
            builder.contentType(MediaType.APPLICATION_JSON).content(VALID_JSON);
        }
        mockMvc.perform(builder).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void returnsCreatedModuleWithoutInternalFields() throws Exception {
        when(service.createModule(any())).thenReturn(response(false));
        mockMvc.perform(post(BASE_URL)
                        .with(user("senior").roles("SENIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.moduleId").value(1))
                .andExpect(jsonPath("$.moduleCode").value("COSC 12013"))
                .andExpect(jsonPath("$.everAssigned").value(false))
                .andExpect(jsonPath("$.createdAt").doesNotExist());
    }

    @Test
    void returnsSearchResultsAndModuleDetails() throws Exception {
        when(service.getModules(" CoSc ")).thenReturn(List.of(response(false)));
        when(service.getModule(1L)).thenReturn(response(true));

        mockMvc.perform(get(BASE_URL).param("search", " CoSc ")
                        .with(user("junior").roles("JUNIOR_STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].moduleCode").value("COSC 12013"));
        mockMvc.perform(get(BASE_URL + "/1")
                        .with(user("junior").roles("JUNIOR_STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.everAssigned").value(true));
    }

    @Test
    void returnsUpdatedModuleAndNoContentOnDelete() throws Exception {
        when(service.updateModule(eq(1L), any())).thenReturn(response(false));
        mockMvc.perform(put(BASE_URL + "/1")
                        .with(user("senior").roles("SENIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moduleName")
                        .value("Introduction to Computer Science"));
        mockMvc.perform(delete(BASE_URL + "/1")
                        .with(user("senior").roles("SENIOR_STAFF"))
                        .with(csrf()))
                .andExpect(status().isNoContent());
        verify(service).deleteModule(1L);
    }

    @Test
    void returnsNotFoundAndConflictMessages() throws Exception {
        when(service.getModule(99L)).thenThrow(new ResponseStatusException(
                HttpStatus.NOT_FOUND, "Course module not found"));
        doThrow(new ResponseStatusException(HttpStatus.CONFLICT,
                "Course module cannot be modified after student assignment"))
                .when(service).deleteModule(1L);

        mockMvc.perform(get(BASE_URL + "/99")
                        .with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Course module not found"));
        mockMvc.perform(delete(BASE_URL + "/1")
                        .with(user("senior").roles("SENIOR_STAFF"))
                        .with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Course module cannot be modified after student assignment"));
    }

    @Test
    void rejectsMalformedNumericInput() throws Exception {
        mockMvc.perform(post(BASE_URL)
                        .with(user("senior").roles("SENIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_JSON.replace("\"yearOfStudy\": 1",
                                "\"yearOfStudy\": \"invalid\"")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
