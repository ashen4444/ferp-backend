package com.ferp.backend.dto;

import java.util.List;

public record StudentModuleAddDropRequest(
        List<StudentAnnualRegistrationRequest.ModuleSelection> additions,
        List<DropSelection> drops
) {
    public record DropSelection(String moduleCode) {
    }
}
