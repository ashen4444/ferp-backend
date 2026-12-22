package com.ferp.backend.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class StudentExcelParserTest {

    private final StudentExcelParser parser =
            new StudentExcelParser();

    private MockMultipartFile createExcelFile(
            Consumer<Sheet> sheetBuilder) throws IOException {

        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream output =
                     new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet("Students");

            sheetBuilder.accept(sheet);

            workbook.write(output);

            return new MockMultipartFile(
                    "file",
                    "students.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    output.toByteArray()
            );
        }
    }

    private void createHeaders(Sheet sheet) {

        Row header = sheet.createRow(0);

        String[] columns = {
                "registration_number",
                "name_with_initials",
                "full_name",
                "university_email",
                "phone_number"
        };

        for (int i = 0; i < columns.length; i++) {
            header.createCell(i).setCellValue(columns[i]);
        }
    }

    @Test
    void shouldReadValidExcelFile() throws IOException {

        MockMultipartFile file = createExcelFile(sheet -> {

            createHeaders(sheet);

            Row row = sheet.createRow(1);

            row.createCell(0).setCellValue("BS/2021/080");
            row.createCell(1).setCellValue("A. B. Fernando");
            row.createCell(2).setCellValue("Amal Bandara Fernando");
            row.createCell(3).setCellValue(
                    "excel-test1@stu.kln.ac.lk"
            );
            row.createCell(4).setCellValue("0771234567");
        });

        var result = parser.parse(file);

        assertEquals(1, result.students().size());
        assertTrue(result.errors().isEmpty());

        var student = result.students().getFirst().student();

        assertEquals(
                "BS/2021/080",
                student.registrationNumber()
        );

        assertEquals(
                "0771234567",
                student.phoneNumber()
        );

        assertEquals(
                2,
                result.students().getFirst().rowNumber()
        );
    }

    @Test
    void shouldRejectIncorrectHeaders() throws IOException {

        MockMultipartFile file = createExcelFile(sheet -> {

            Row header = sheet.createRow(0);

            header.createCell(0).setCellValue("wrong_column");
        });

        assertThrows(
                IllegalArgumentException.class,
                () -> parser.parse(file)
        );
    }

    @Test
    void shouldReportMissingColumns() throws IOException {

        MockMultipartFile file = createExcelFile(sheet -> {

            createHeaders(sheet);

            Row row = sheet.createRow(1);

            row.createCell(0).setCellValue("BS/2021/080");
            row.createCell(1).setCellValue("A. B. Fernando");
            row.createCell(2).setCellValue("Amal Fernando");
            row.createCell(3).setCellValue(
                    "excel-test1@stu.kln.ac.lk"
            );
        });

        var result = parser.parse(file);

        assertEquals(1, result.errors().size());
        assertTrue(result.students().isEmpty());
    }

    @Test
    void shouldRejectFormulaCells() throws IOException {

        MockMultipartFile file = createExcelFile(sheet -> {

            createHeaders(sheet);

            Row row = sheet.createRow(1);

            row.createCell(0).setCellValue("BS/2021/080");
            row.createCell(1).setCellValue("A. B. Fernando");
            row.createCell(2).setCellValue("Amal Fernando");
            row.createCell(3).setCellFormula("1+1");
            row.createCell(4).setCellValue("0771234567");
        });

        var result = parser.parse(file);

        assertEquals(1, result.errors().size());

        assertTrue(
                result.errors().getFirst()
                        .message().contains("Formula")
        );
    }

    @Test
    void shouldRejectExcelWithoutStudents()
            throws IOException {

        MockMultipartFile file = createExcelFile(
                this::createHeaders
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> parser.parse(file)
        );
    }
}

