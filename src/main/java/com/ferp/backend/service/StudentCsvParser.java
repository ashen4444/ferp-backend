
package com.ferp.backend.service;

import com.ferp.backend.dto.StudentImportRow;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.List;

@Component
public class StudentCsvParser {

    private static final List<String> EXPECTED_HEADERS = List.of(
            "registration_number",
            "name_with_initials",
            "full_name",
            "university_email",
            "phone_number"
    );

    public CsvParseResult parse(MultipartFile file)
            throws IOException {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(
                    "CSV file is required and cannot be empty"
            );
        }

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(false)
                .setTrim(true)
                .get();

        List<CsvStudentRow> students = new ArrayList<>();
        List<CsvRowError> errors = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(
                        file.getInputStream(),
                        StandardCharsets.UTF_8))) {

            // Skip the UTF-8 BOM if it exists.

            reader.mark(1);
            int firstCharacter = reader.read();

            if (firstCharacter != '\uFEFF'
                    && firstCharacter != -1) {
                reader.reset();
            }

            try (CSVParser parser = format.parse(reader)) {

                // Validate the CSV column names and order.

                if (!parser.getHeaderNames()
                        .equals(EXPECTED_HEADERS)) {

                    throw new IllegalArgumentException(
                            "Invalid CSV columns. Expected: "
                                    + String.join(", ", EXPECTED_HEADERS)
                    );
                }

                for (CSVRecord record : parser) {

                    long rowNumber = record.getRecordNumber();

                    // Each row must contain exactly five values.

                    if (record.size() != 5) {

                        errors.add(new CsvRowError(
                                rowNumber,
                                "Expected 5 columns but found "
                                        + record.size()
                        ));

                        continue;
                    }

                    StudentImportRow student = new StudentImportRow(
                            record.get(0),
                            record.get(1),
                            record.get(2),
                            record.get(3),
                            record.get(4)
                    );

                    students.add(new CsvStudentRow(
                            rowNumber,
                            student
                    ));
                }
            }
        }

        if (students.isEmpty() && errors.isEmpty()) {
            throw new IllegalArgumentException(
                    "CSV file contains no student records"
            );
        }

        return new CsvParseResult(students, errors);
    }

    public record CsvStudentRow(
            long rowNumber,
            StudentImportRow student
    ) {
    }

    public record CsvRowError(
            long rowNumber,
            String message
    ) {
    }

    public record CsvParseResult(
            List<CsvStudentRow> students,
            List<CsvRowError> errors
    ) {
    }
}
