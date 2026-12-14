package com.ferp.backend.exception;

public class StaffAccountNotFoundException
        extends RuntimeException {

    public StaffAccountNotFoundException() {
        super("Staff account not found");
    }
}