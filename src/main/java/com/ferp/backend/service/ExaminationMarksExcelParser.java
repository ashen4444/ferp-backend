package com.ferp.backend.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Component
public class ExaminationMarksExcelParser {

    public static final int MAX_ROWS = 1000;
    public static final long MAX_FILE_BYTES = 5L * 1024 * 1024;
    private static final String REGISTRATION_HEADER = "registration_number";
    private static final String MARKS_HEADER = "marks";

    public byte[] template() {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Examination marks");
            Row header = sheet.createRow(0);
            header.createCell(0, CellType.STRING).setCellValue(REGISTRATION_HEADER);
            header.createCell(1, CellType.STRING).setCellValue(MARKS_HEADER);
            sheet.setColumnWidth(0, 24 * 256);
            sheet.setColumnWidth(1, 12 * 256);
            sheet.createFreezePane(0, 1);
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException error) {
            throw new IllegalStateException("Could not create examination marks template", error);
        }
    }

    public List<ParsedRow> parse(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("A nonempty .xlsx file is required");
        }
        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw new IllegalArgumentException("Only .xlsx Excel files are supported");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("Excel file exceeds the 5 MB limit");
        }
        try (InputStream input = new BufferedInputStream(file.getInputStream());
             Workbook workbook = WorkbookFactory.create(input)) {
            if (!(workbook instanceof XSSFWorkbook xlsx) || xlsx.isMacroEnabled()) {
                throw new IllegalArgumentException("The file must be a standard .xlsx workbook without macros");
            }
            if (!xlsx.getExternalLinksTables().isEmpty()) {
                throw new IllegalArgumentException("External workbook links are not allowed");
            }
            if (workbook.getNumberOfSheets() != 1) {
                throw new IllegalArgumentException("The workbook must contain exactly one worksheet");
            }
            Sheet sheet = workbook.getSheetAt(0);
            Row header = sheet.getRow(0);
            if (header == null || header.getLastCellNum() != 2
                    || !REGISTRATION_HEADER.equals(headerValue(header.getCell(0)))
                    || !MARKS_HEADER.equals(headerValue(header.getCell(1)))) {
                throw new IllegalArgumentException(
                        "Expected exactly these columns in order: registration_number, marks");
            }
            if (sheet.getLastRowNum() < 1) {
                throw new IllegalArgumentException("Excel file contains no marks rows");
            }
            if (sheet.getLastRowNum() > MAX_ROWS) {
                throw new IllegalArgumentException("Excel file exceeds the 1000-row limit");
            }
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            List<ParsedRow> rows = new ArrayList<>();
            for (int index = 1; index <= sheet.getLastRowNum(); index++) {
                Row row = sheet.getRow(index);
                List<String> errors = new ArrayList<>();
                String registration = "";
                String marks = "";
                if (row == null) {
                    errors.add("Empty Excel row");
                } else {
                    if (row.getLastCellNum() > 2) errors.add("Unexpected extra columns");
                    Cell registrationCell = row.getCell(0);
                    if (registrationCell != null && registrationCell.getCellType() == CellType.FORMULA) {
                        errors.add("Formula cells are not allowed");
                    } else {
                        registration = formatter.formatCellValue(registrationCell).strip();
                    }
                    Cell marksCell = row.getCell(1);
                    if (marksCell != null && marksCell.getCellType() == CellType.FORMULA) {
                        errors.add("Formula cells are not allowed");
                    } else if (marksCell != null && marksCell.getCellType() == CellType.NUMERIC) {
                        if (DateUtil.isCellDateFormatted(marksCell)) {
                            errors.add("Dates are not valid marks");
                        } else {
                            marks = BigDecimal.valueOf(marksCell.getNumericCellValue()).toPlainString();
                        }
                    } else {
                        marks = formatter.formatCellValue(marksCell).strip();
                    }
                }
                rows.add(new ParsedRow(index + 1, registration, marks, List.copyOf(errors)));
            }
            return rows;
        } catch (IllegalArgumentException error) {
            throw error;
        } catch (Exception error) {
            throw new IllegalArgumentException("The uploaded file is not a valid .xlsx workbook", error);
        }
    }

    private String headerValue(Cell cell) {
        return cell != null && cell.getCellType() == CellType.STRING
                ? cell.getStringCellValue().strip() : "";
    }

    public record ParsedRow(int rowNumber, String registrationNumber, String marks,
                            List<String> errors) { }
}
