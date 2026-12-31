package com.ferp.backend.controller;

import com.ferp.backend.dto.ExaminationMarksPreviewResponse;
import com.ferp.backend.dto.ExaminationMarksRowsRequest;
import com.ferp.backend.dto.ExaminationMarksSaveResponse;
import com.ferp.backend.exception.ExaminationMarksValidationException;
import com.ferp.backend.service.ExaminationMarksImportService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ExaminationMarksImportController.class)
@Import(com.ferp.backend.config.SecurityConfig.class)
class ExaminationMarksImportControllerTest {

    private static final String BASE =
            "/api/examination-results/sessions/50";

    private static final String ROWS = """
            {"rows":[{"rowNumber":2,"registrationNumber":"BS/2021/078","marks":"84.00"}]}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ExaminationMarksImportService service;

    private static Stream<Arguments> authorization() {
        return Stream.of("template", "preview", "validate", "save")
                .flatMap(endpoint -> Stream.of(
                                "JUNIOR_STAFF",
                                "SENIOR_STAFF",
                                "SYSTEM_ADMIN",
                                "STUDENT",
                                "ANONYMOUS"
                        )
                        .map(role -> Arguments.of(
                                endpoint,
                                role,
                                role.equals("ANONYMOUS") ? 401
                                        : role.equals("JUNIOR_STAFF") ? 200 : 403
                        )));
    }

    @ParameterizedTest
    @MethodSource("authorization")
    void restrictsEveryImportEndpointToJuniorStaff(
            String endpoint,
            String role,
            int expected
    ) throws Exception {

        RequestBuilder request = request(endpoint, true, role);

        when(service.template(anyLong(), anyString()))
                .thenReturn(new byte[]{1});

        mvc.perform(request)
                .andExpect(status().is(expected));

        if (expected == 401 || expected == 403) {
            verifyNoInteractions(service);
        }
    }

    @Test
    void returnsTemplateAndAttributesPreviewValidationAndSaveToAuthenticatedStaff()
            throws Exception {

        when(service.template(50L, "junior"))
                .thenReturn(new byte[]{1, 2});

        var preview = new ExaminationMarksPreviewResponse(
                50L,
                true,
                List.of(
                        new ExaminationMarksPreviewResponse.Row(
                                2,
                                "BS/2021/078",
                                "Bimal Student",
                                "84.00",
                                new BigDecimal("84.00"),
                                "A",
                                "A",
                                ExaminationMarksPreviewResponse.ValidationStatus.VALID,
                                List.of()
                        )
                ),
                List.of()
        );

        when(service.preview(eq(50L), any(), eq("junior")))
                .thenReturn(preview);

        when(service.validateEdited(eq(50L), any(), eq("junior")))
                .thenReturn(preview);

        when(service.save(eq(50L), any(), eq("junior")))
                .thenReturn(
                        new ExaminationMarksSaveResponse(
                                50L,
                                1,
                                "UNPUBLISHED"
                        )
                );

        mvc.perform(
                        get(BASE + "/template")
                                .with(user("junior").roles("JUNIOR_STAFF"))
                )
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Content-Disposition",
                        "attachment; filename=examination-marks-template.xlsx"
                ));

        mvc.perform(
                        multipart(BASE + "/preview")
                                .file(new MockMultipartFile(
                                        "file",
                                        "marks.xlsx",
                                        null,
                                        new byte[]{1}
                                ))
                                .with(user("junior").roles("JUNIOR_STAFF"))
                                .with(csrf())
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].calculatedGrade").value("A"));

        mvc.perform(
                        post(BASE + "/validate")
                                .with(user("junior").roles("JUNIOR_STAFF"))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ROWS)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canSave").value(true));

        mvc.perform(
                        post(BASE + "/save")
                                .with(user("junior").roles("JUNIOR_STAFF"))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ROWS)
                )
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.publicationStatus").value("UNPUBLISHED")
                );

        verify(service).save(
                eq(50L),
                argThat(rows ->
                        rows.rows()
                                .getFirst()
                                .marks()
                                .equals("84.00")
                ),
                eq("junior")
        );
    }

    @Test
    void postEndpointsRequireCsrf() throws Exception {

        for (String endpoint : List.of(
                "preview",
                "validate",
                "save"
        )) {
            mvc.perform(
                            request(endpoint, false, "JUNIOR_STAFF")
                    )
                    .andExpect(status().isForbidden());
        }

        verifyNoInteractions(service);
    }

    @Test
    void returnsStructuredConflictForStaleSave() throws Exception {

        var failed = new ExaminationMarksPreviewResponse(
                50L,
                false,
                List.of(
                        new ExaminationMarksPreviewResponse.Row(
                                2,
                                "BS/2021/078",
                                "Bimal Student",
                                "84",
                                new BigDecimal("84"),
                                null,
                                null,
                                ExaminationMarksPreviewResponse.ValidationStatus.INVALID,
                                List.of(
                                        "Examination marks or grades have already been saved"
                                )
                        )
                ),
                List.of()
        );

        when(service.save(eq(50L), any(), eq("junior")))
                .thenThrow(
                        new ExaminationMarksValidationException(
                                HttpStatus.CONFLICT,
                                failed
                        )
                );

        mvc.perform(
                        post(BASE + "/save")
                                .with(user("junior").roles("JUNIOR_STAFF"))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ROWS)
                )
                .andExpect(status().isConflict())
                .andExpect(
                        jsonPath("$.rows[0].errors[0]")
                                .value(
                                        "Examination marks or grades have already been saved"
                                )
                );
    }

    // Build normal and multipart requests using their own builder types.
    // Return RequestBuilder only after authentication and CSRF are applied.

    private RequestBuilder request(
            String endpoint,
            boolean csrfEnabled,
            String role
    ) {
        return switch (endpoint) {

            case "template" -> {
                var builder = get(BASE + "/template");

                if (!role.equals("ANONYMOUS")) {
                    builder.with(user("staff").roles(role));
                }

                yield builder;
            }

            case "preview" -> {
                var builder = multipart(BASE + "/preview")
                        .file(new MockMultipartFile(
                                "file",
                                "marks.xlsx",
                                null,
                                new byte[]{1}
                        ));

                if (!role.equals("ANONYMOUS")) {
                    builder.with(user("staff").roles(role));
                }

                if (csrfEnabled) {
                    builder.with(csrf());
                }

                yield builder;
            }

            default -> {
                var builder = post(BASE + "/" + endpoint)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ROWS);

                if (!role.equals("ANONYMOUS")) {
                    builder.with(user("staff").roles(role));
                }

                if (csrfEnabled) {
                    builder.with(csrf());
                }

                yield builder;
            }
        };
    }
}
