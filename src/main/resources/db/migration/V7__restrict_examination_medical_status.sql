DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM examination_attempts WHERE medical_status = 'PENDING') THEN
        RAISE EXCEPTION 'Cannot enforce final medical statuses: historical PENDING examination attempts require explicit review';
    END IF;
END $$;

ALTER TABLE examination_attempts
    DROP CONSTRAINT chk_examination_attempt_medical_status;

ALTER TABLE examination_attempts
    ADD CONSTRAINT chk_examination_attempt_medical_status
    CHECK (medical_status IN ('NOT_APPLIED', 'APPROVED', 'REJECTED'));
