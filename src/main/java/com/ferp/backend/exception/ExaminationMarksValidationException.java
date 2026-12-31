package com.ferp.backend.exception;

import com.ferp.backend.dto.ExaminationMarksPreviewResponse;
import org.springframework.http.HttpStatus;

public class ExaminationMarksValidationException extends RuntimeException {
    private final HttpStatus status;
    private final ExaminationMarksPreviewResponse preview;

    public ExaminationMarksValidationException(HttpStatus status,
            ExaminationMarksPreviewResponse preview) {
        super("Examination marks validation failed");
        this.status = status;
        this.preview = preview;
    }

    public HttpStatus getStatus() { return status; }
    public ExaminationMarksPreviewResponse getPreview() { return preview; }
}
