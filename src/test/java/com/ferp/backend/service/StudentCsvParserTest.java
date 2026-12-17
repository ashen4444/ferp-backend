
package com.ferp.backend.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class StudentCsvParserTest {

    private final StudentCsvParser parser = new StudentCsvParser();

    private static final String HEADER =
            "registration_number,name_with_initials,full_name,"
                    + "university_email,phone_number\n";

    private MockMultipartFile csv(String content) {
        return new MockMultipartFile(
                "file",
                "students.csv",
                "text/csv",
                content.getBytes(StandardCharsets.UTF_8)
        );
    }

    @Test
    void shouldParseValidCsv() throws IOException {

        String content = HEADER
                + "BS/2021/078,A. B. Fernando,Amal Bandara Fernando,"
                + "fernand-bs21078@stu.kln.ac.lk,0771234567\n";

        var result = parser.parse(csv(content));

        assertEquals(1, result.students().size());
        assertTrue(result.errors().isEmpty());

        assertEquals(
                "BS/2021/078",
                result.students().getFirst()
                        .student().registrationNumber()
        );

        assertEquals(1, result.students().getFirst().rowNumber());
    }

    @Test
    void shouldRejectIncorrectHeaders() {

        String content =
                "registration_number,full_name,phone_number\n"
                        + "BS/2021/078,Amal Fernando,0771234567\n";

        assertThrows(
                IllegalArgumentException.class,
                () -> parser.parse(csv(content))
        );
    }

    @Test
    void shouldReportIncorrectColumnCount() throws IOException {

        String content = HEADER
                + "BS/2021/078,A. B. Fernando,Amal Fernando\n";

        var result = parser.parse(csv(content));

        assertEquals(1, result.errors().size());
        assertTrue(result.students().isEmpty());
        assertEquals(1, result.errors().getFirst().rowNumber());
    }

    @Test
    void shouldRejectCsvWithoutStudentRecords() {

        assertThrows(
                IllegalArgumentException.class,
                () -> parser.parse(csv(HEADER))
        );
    }

    @Test
    void shouldSupportUtf8Bom() throws IOException {

        String content = "\uFEFF" + HEADER
                + "BS/2021/078,A. B. Fernando,Amal Fernando,"
                + "fernand-bs21078@stu.kln.ac.lk,0771234567\n";

        var result = parser.parse(csv(content));

        assertEquals(1, result.students().size());
        assertTrue(result.errors().isEmpty());
    }

    @Test
    void shouldHandleQuotedCommas() throws IOException {

        String content = HEADER
                + "BS/2021/078,A. B. Fernando,"
                + "\"Fernando, Amal Bandara\","
                + "fernand-bs21078@stu.kln.ac.lk,0771234567\n";

        var result = parser.parse(csv(content));

        assertEquals(
                "Fernando, Amal Bandara",
                result.students().getFirst().student().fullName()
        );
    }

    @Test
    void shouldRejectEmptyFile() {

        assertThrows(
                IllegalArgumentException.class,
                () -> parser.parse(csv(""))
        );
    }
}

