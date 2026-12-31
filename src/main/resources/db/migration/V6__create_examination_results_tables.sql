CREATE TABLE examination_sessions (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    module_id BIGINT NOT NULL,
    examination_academic_year VARCHAR(9) NOT NULL,
    semester SMALLINT NOT NULL,
    attendance_status VARCHAR(20) NOT NULL DEFAULT 'NOT_COMPLETED',
    attendance_completed_by BIGINT,
    attendance_completed_at TIMESTAMPTZ,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_examination_session_module_year UNIQUE (module_id, examination_academic_year),
    CONSTRAINT fk_examination_session_module FOREIGN KEY (module_id)
        REFERENCES course_modules(module_id) ON DELETE RESTRICT,
    CONSTRAINT fk_examination_session_attendance_completed_by FOREIGN KEY (attendance_completed_by)
        REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT fk_examination_session_created_by FOREIGN KEY (created_by)
        REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_examination_session_year CHECK (
        examination_academic_year ~ '^[0-9]{4}/[0-9]{4}$'
        AND SPLIT_PART(examination_academic_year, '/', 2)::INTEGER =
            SPLIT_PART(examination_academic_year, '/', 1)::INTEGER + 1
    ),
    CONSTRAINT chk_examination_session_semester CHECK (semester IN (1, 2)),
    CONSTRAINT chk_examination_session_attendance_status CHECK (
        attendance_status IN ('NOT_COMPLETED', 'COMPLETED')
    ),
    CONSTRAINT chk_examination_session_attendance_metadata CHECK (
        (attendance_status = 'NOT_COMPLETED'
            AND attendance_completed_by IS NULL AND attendance_completed_at IS NULL)
        OR (attendance_status = 'COMPLETED'
            AND attendance_completed_by IS NOT NULL AND attendance_completed_at IS NOT NULL)
    )
);

CREATE INDEX idx_examination_sessions_created_by ON examination_sessions(created_by);
CREATE INDEX idx_examination_sessions_attendance_completed_by
    ON examination_sessions(attendance_completed_by) WHERE attendance_completed_by IS NOT NULL;

CREATE TABLE repeat_medical_registrations (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_module_registration_id BIGINT NOT NULL,
    examination_session_id BIGINT NOT NULL,
    registration_type VARCHAR(20) NOT NULL,
    registration_status VARCHAR(20) NOT NULL DEFAULT 'REGISTERED',
    created_by BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_repeat_medical_session_registration
        UNIQUE (examination_session_id, student_module_registration_id),
    CONSTRAINT fk_repeat_medical_original_registration FOREIGN KEY (student_module_registration_id)
        REFERENCES student_module_registrations(id) ON DELETE RESTRICT,
    CONSTRAINT fk_repeat_medical_session FOREIGN KEY (examination_session_id)
        REFERENCES examination_sessions(id) ON DELETE RESTRICT,
    CONSTRAINT fk_repeat_medical_created_by FOREIGN KEY (created_by)
        REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT fk_repeat_medical_updated_by FOREIGN KEY (updated_by)
        REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_repeat_medical_type CHECK (registration_type IN ('REPEAT', 'MEDICAL')),
    CONSTRAINT chk_repeat_medical_status CHECK (registration_status IN ('REGISTERED', 'CANCELLED'))
);

CREATE INDEX idx_repeat_medical_original_registration
    ON repeat_medical_registrations(student_module_registration_id);
CREATE INDEX idx_repeat_medical_created_by ON repeat_medical_registrations(created_by);
CREATE INDEX idx_repeat_medical_updated_by
    ON repeat_medical_registrations(updated_by) WHERE updated_by IS NOT NULL;

CREATE TABLE examination_attempts (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_module_registration_id BIGINT NOT NULL,
    examination_session_id BIGINT NOT NULL,
    repeat_medical_registration_id BIGINT,
    attempt_number SMALLINT NOT NULL,
    attempt_type VARCHAR(25) NOT NULL,
    attendance_status VARCHAR(20) NOT NULL DEFAULT 'NOT_RECORDED',
    medical_status VARCHAR(20) NOT NULL DEFAULT 'NOT_APPLIED',
    withheld_status VARCHAR(30) NOT NULL DEFAULT 'NONE',
    marks NUMERIC(5,2),
    calculated_grade VARCHAR(3),
    official_grade VARCHAR(3),
    publication_status VARCHAR(20) NOT NULL DEFAULT 'UNPUBLISHED',
    created_by BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_by BIGINT,
    published_at TIMESTAMPTZ,

    CONSTRAINT uq_examination_attempt_registration_number
        UNIQUE (student_module_registration_id, attempt_number),
    CONSTRAINT uq_examination_attempt_session_registration
        UNIQUE (examination_session_id, student_module_registration_id),
    CONSTRAINT fk_examination_attempt_original_registration FOREIGN KEY (student_module_registration_id)
        REFERENCES student_module_registrations(id) ON DELETE RESTRICT,
    CONSTRAINT fk_examination_attempt_session FOREIGN KEY (examination_session_id)
        REFERENCES examination_sessions(id) ON DELETE RESTRICT,
    CONSTRAINT fk_examination_attempt_repeat_medical_registration FOREIGN KEY (repeat_medical_registration_id)
        REFERENCES repeat_medical_registrations(id) ON DELETE RESTRICT,
    CONSTRAINT fk_examination_attempt_created_by FOREIGN KEY (created_by)
        REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT fk_examination_attempt_updated_by FOREIGN KEY (updated_by)
        REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT fk_examination_attempt_published_by FOREIGN KEY (published_by)
        REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_examination_attempt_number CHECK (attempt_number >= 1),
    CONSTRAINT chk_examination_attempt_type CHECK (
        attempt_type IN ('INITIAL', 'ORDINARY_REPEAT', 'MEDICAL_FOLLOW_UP', 'WH_REPEAT')
    ),
    CONSTRAINT chk_examination_attempt_registration_reference CHECK (
        (attempt_type = 'INITIAL' AND attempt_number = 1 AND repeat_medical_registration_id IS NULL)
        OR (attempt_type IN ('ORDINARY_REPEAT', 'MEDICAL_FOLLOW_UP', 'WH_REPEAT')
            AND attempt_number > 1 AND repeat_medical_registration_id IS NOT NULL)
    ),
    CONSTRAINT chk_examination_attempt_attendance_status CHECK (
        attendance_status IN ('NOT_RECORDED', 'PRESENT', 'ABSENT')
    ),
    CONSTRAINT chk_examination_attempt_medical_status CHECK (
        medical_status IN ('NOT_APPLIED', 'PENDING', 'APPROVED', 'REJECTED')
    ),
    CONSTRAINT chk_examination_attempt_withheld_status CHECK (
        withheld_status IN ('NONE', 'UNDER_INVESTIGATION', 'CLEARED', 'PENALTY_CONFIRMED')
    ),
    CONSTRAINT chk_examination_attempt_marks CHECK (marks BETWEEN 0 AND 100),
    CONSTRAINT chk_examination_attempt_calculated_grade CHECK (
        calculated_grade IN ('A+', 'A', 'A-', 'B+', 'B', 'B-', 'C+', 'C', 'C-', 'D+', 'D', 'E')
    ),
    CONSTRAINT chk_examination_attempt_official_grade CHECK (
        official_grade IN ('A+', 'A', 'A-', 'B+', 'B', 'B-', 'C+', 'C', 'C-', 'D+', 'D', 'E')
    ),
    CONSTRAINT chk_examination_attempt_publication_status CHECK (
        publication_status IN ('UNPUBLISHED', 'PUBLISHED')
    ),
    CONSTRAINT chk_examination_attempt_publication_metadata CHECK (
        (publication_status = 'UNPUBLISHED' AND published_by IS NULL AND published_at IS NULL)
        OR (publication_status = 'PUBLISHED'
            AND published_by IS NOT NULL AND published_at IS NOT NULL)
    )
);

CREATE UNIQUE INDEX uq_examination_attempt_repeat_medical_registration
    ON examination_attempts(repeat_medical_registration_id)
    WHERE repeat_medical_registration_id IS NOT NULL;
CREATE INDEX idx_examination_attempts_created_by ON examination_attempts(created_by);
CREATE INDEX idx_examination_attempts_updated_by
    ON examination_attempts(updated_by) WHERE updated_by IS NOT NULL;
CREATE INDEX idx_examination_attempts_published_by
    ON examination_attempts(published_by) WHERE published_by IS NOT NULL;
