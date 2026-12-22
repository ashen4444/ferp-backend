
package com.ferp.backend.service;

import com.ferp.backend.dto.StudentImportRow;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Component
public class StudentExcelParser {

    private static final List<String> EXPECTED_HEADERS = List.of(
            "registration_number",
            "name_with_initials",
            "full_name",
            "university_email",
            "phone_number"
    );

    public StudentCsvParser.CsvParseResult parse(
            MultipartFile file) throws IOException {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(
                    "Excel file is required and cannot be empty"
            );
        }

        String filename = file.getOriginalFilename();

        if (filename == null ||
                !filename.toLowerCase(Locale.ROOT)
                        .endsWith(".xlsx")) {

            throw new IllegalArgumentException(
                    "Only .xlsx Excel files are supported"
            );
        }

        List<StudentCsvParser.CsvStudentRow> students =
                new ArrayList<>();

        List<StudentCsvParser.CsvRowError> errors =
                new ArrayList<>();

        DataFormatter formatter = new DataFormatter(Locale.ROOT);

        try (InputStream inputStream =
                     new BufferedInputStream(file.getInputStream());
             Workbook workbook =
                     WorkbookFactory.create(inputStream)) {

            if (!(workbook instanceof XSSFWorkbook)) {
                throw new IllegalArgumentException(
                        "The uploaded file must be a valid .xlsx workbook"
                );
            }

            if (workbook.getNumberOfSheets() == 0) {
                throw new IllegalArgumentException(
                        "Excel file contains no worksheets"
                );
            }

            // Read the first worksheet.

            Sheet sheet = workbook.getSheetAt(0);

            // The first row must contain column headers.

            Row headerRow = sheet.getRow(0);

            if (headerRow == null) {
                throw new IllegalArgumentException(
                        "Excel file has no header row"
                );
            }

            List<String> actualHeaders = new ArrayList<>();

            int headerColumnCount =
                    Math.max(0, headerRow.getLastCellNum());

            for (int column = 0;
                 column < headerColumnCount;
                 column++) {

                Cell cell = headerRow.getCell(column);

                actualHeaders.add(
                        formatter.formatCellValue(cell).trim()
                );
            }

            if (!actualHeaders.equals(EXPECTED_HEADERS)) {
                throw new IllegalArgumentException(
                        "Invalid Excel columns. Expected: "
                                + String.join(
                                ", ",
                                EXPECTED_HEADERS
                        )
                );
            }

            // Process student records beginning at Excel row 2.

            for (int rowIndex = 1;
                 rowIndex <= sheet.getLastRowNum();
                 rowIndex++) {

                Row row = sheet.getRow(rowIndex);

                long rowNumber = rowIndex + 1L;

                if (row == null) {

                    errors.add(new StudentCsvParser.CsvRowError(
                            rowNumber,
                            "Empty Excel row"
                    ));

                    continue;
                }

                int columnCount =
                        Math.max(0, row.getLastCellNum());

                // Each student row must contain five columns.

                if (columnCount != 5) {

                    errors.add(new StudentCsvParser.CsvRowError(
                            rowNumber,
                            "Expected 5 columns but found "
                                    + columnCount
                    ));

                    continue;
                }

                // Do not accept formulas in student data.

                boolean containsFormula = false;

                for (int column = 0; column < 5; column++) {

                    Cell cell = row.getCell(column);

                    if (cell != null &&
                            cell.getCellType() == CellType.FORMULA) {

                        containsFormula = true;
                        break;
                    }
                }

                if (containsFormula) {

                    errors.add(new StudentCsvParser.CsvRowError(
                            rowNumber,
                            "Formula cells are not allowed"
                    ));

                    continue;
                }

                // Extract all five values as text.

                String registrationNumber =
                        readCell(row, 0, formatter);

                String nameWithInitials =
                        readCell(row, 1, formatter);

                String fullName =
                        readCell(row, 2, formatter);

                String universityEmail =
                        readCell(row, 3, formatter);

                String phoneNumber =
                        readCell(row, 4, formatter);

                StudentImportRow student = new StudentImportRow(
                        registrationNumber,
                        nameWithInitials,
                        fullName,
                        universityEmail,
                        phoneNumber
                );

                students.add(
                        new StudentCsvParser.CsvStudentRow(
                                rowNumber,
                                student
                        )
                );
            }
        }

        if (students.isEmpty() && errors.isEmpty()) {

            throw new IllegalArgumentException(
                    "Excel file contains no student records"
            );
        }

        return new StudentCsvParser.CsvParseResult(
                students,
                errors
        );
    }

    private String readCell(
            Row row,
            int column,
            DataFormatter formatter) {

        Cell cell = row.getCell(column);

        if (cell == null) {
            return "";
        }

        return formatter.formatCellValue(cell).trim();
    }
}

