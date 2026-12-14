package com.ferp.backend.controller;

import com.ferp.backend.dto.StaffAccountResponse;
import com.ferp.backend.service.StaffAccountService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import com.ferp.backend.dto.CreateStaffAccountRequest;
import com.ferp.backend.exception.DuplicateUsernameException;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

import com.ferp.backend.exception.StaffAccountNotFoundException;
import com.ferp.backend.service.SessionRevocationService;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import com.ferp.backend.dto.ResetStaffPasswordRequest;


@RestController
@RequestMapping("/api/admin/staff")
public class StaffAccountController {

    private final StaffAccountService staffAccountService;
    private final SessionRevocationService sessionRevocationService;

    public StaffAccountController(
            StaffAccountService staffAccountService,
            SessionRevocationService sessionRevocationService) {

        this.staffAccountService = staffAccountService;
        this.sessionRevocationService = sessionRevocationService;
    }

    @GetMapping
    public List<StaffAccountResponse> getStaffAccounts() {

        return staffAccountService.getStaffAccounts();
    }

    @PostMapping
    public ResponseEntity<?> createStaffAccount(
            @Valid @RequestBody CreateStaffAccountRequest request) {

        try {

            StaffAccountResponse response =
                    staffAccountService.createStaffAccount(request);

            return ResponseEntity
                    .status(HttpStatus.CREATED)
                    .body(response);

        } catch (DuplicateUsernameException exception) {

            return ResponseEntity
                    .status(HttpStatus.CONFLICT)
                    .body(Map.of(
                            "message", "Username already exists"
                    ));

        } catch (IllegalArgumentException exception) {

            return ResponseEntity
                    .badRequest()
                    .body(Map.of(
                            "message", "Invalid staff account details"
                    ));

        } catch (DataIntegrityViolationException exception) {

            return ResponseEntity
                    .status(HttpStatus.CONFLICT)
                    .body(Map.of(
                            "message", "Account creation conflicts with existing data"
                    ));
        }
    }

    @PatchMapping("/{id}/disable")
    public ResponseEntity<?> disableStaffAccount(
            @PathVariable("id") Long id) {

        try {

            StaffAccountResponse response =
                    staffAccountService.disableStaffAccount(id);

            sessionRevocationService.revokeAllSessions(
                    response.username());

            return ResponseEntity.ok(response);

        } catch (StaffAccountNotFoundException exception) {

            return ResponseEntity
                    .status(HttpStatus.NOT_FOUND)
                    .body(Map.of(
                            "message", "Staff account not found"
                    ));
        }
    }

    @PatchMapping("/{id}/reactivate")
    public ResponseEntity<?> reactivateStaffAccount(
            @PathVariable("id") Long id) {

        try {

            StaffAccountResponse response =
                    staffAccountService.reactivateStaffAccount(id);

            return ResponseEntity.ok(response);

        } catch (StaffAccountNotFoundException exception) {

            return ResponseEntity
                    .status(HttpStatus.NOT_FOUND)
                    .body(Map.of(
                            "message", "Staff account not found"
                    ));
        }
    }


    @PostMapping("/{id}/reset-password")
    public ResponseEntity<?> resetStaffPassword(
            @PathVariable("id") Long id,
            @Valid @RequestBody ResetStaffPasswordRequest request) {

        try {

            StaffAccountResponse response =
                    staffAccountService.resetStaffPassword(id, request);

            sessionRevocationService.revokeAllSessions(
                    response.username());

            return ResponseEntity.ok(response);

        } catch (StaffAccountNotFoundException exception) {

            return ResponseEntity
                    .status(HttpStatus.NOT_FOUND)
                    .body(Map.of(
                            "message", "Staff account not found"
                    ));

        } catch (IllegalArgumentException exception) {

            return ResponseEntity
                    .badRequest()
                    .body(Map.of(
                            "message",
                            "The selected temporary password cannot be used. Please choose another password."
                    ));
        }
    }
}
