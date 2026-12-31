package com.ferp.backend.dto;

import java.util.List;

public record ExaminationMarksRowsRequest(List<Row> rows) {
    public record Row(int rowNumber, String registrationNumber, String marks) { }
}
