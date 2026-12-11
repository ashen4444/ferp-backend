package com.ferp.backend.controller;

import com.ferp.backend.dto.StaffAccountResponse;
import com.ferp.backend.service.StaffAccountService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/staff")
public class StaffAccountController {

    private final StaffAccountService staffAccountService;

    public StaffAccountController(
            StaffAccountService staffAccountService) {

        this.staffAccountService = staffAccountService;
    }

    @GetMapping
    public List<StaffAccountResponse> getStaffAccounts() {

        return staffAccountService.getStaffAccounts();
    }
}