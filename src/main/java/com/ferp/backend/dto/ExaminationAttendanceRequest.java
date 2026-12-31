package com.ferp.backend.dto;

import java.util.List;

public record ExaminationAttendanceRequest(List<Entry> entries) {
    public record Entry(String registrationNumber, String attendanceStatus) { }
}
