CREATE TABLE student_annual_registrations (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id BIGINT NOT NULL,
    academic_year VARCHAR(9) NOT NULL,
    academic_level SMALLINT NOT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_student_annual_registration_student_year
        UNIQUE (student_id, academic_year),
    CONSTRAINT fk_student_annual_registration_student
        FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE RESTRICT,
    CONSTRAINT fk_student_annual_registration_created_by
        FOREIGN KEY (created_by) REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_student_annual_registration_academic_year
        CHECK (
            academic_year ~ '^[0-9]{4}/[0-9]{4}$'
            AND SPLIT_PART(academic_year, '/', 2)::INTEGER =
                SPLIT_PART(academic_year, '/', 1)::INTEGER + 1
        ),
    CONSTRAINT chk_student_annual_registration_academic_level
        CHECK (academic_level BETWEEN 1 AND 4)
);

CREATE INDEX idx_student_annual_registrations_created_by
    ON student_annual_registrations(created_by);

CREATE TABLE student_module_registrations (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    annual_registration_id BIGINT NOT NULL,
    module_id BIGINT NOT NULL,
    registration_category VARCHAR(20) NOT NULL,
    registration_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_student_module_registration_annual_module
        UNIQUE (annual_registration_id, module_id),
    CONSTRAINT fk_student_module_registration_annual
        FOREIGN KEY (annual_registration_id)
            REFERENCES student_annual_registrations(id) ON DELETE RESTRICT,
    CONSTRAINT fk_student_module_registration_module
        FOREIGN KEY (module_id) REFERENCES course_modules(module_id) ON DELETE RESTRICT,
    CONSTRAINT fk_student_module_registration_created_by
        FOREIGN KEY (created_by) REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_student_module_registration_category
        CHECK (registration_category IN ('COMPULSORY', 'OPTIONAL', 'AUXILIARY')),
    CONSTRAINT chk_student_module_registration_status
        CHECK (registration_status IN ('ACTIVE', 'DROPPED'))
);

CREATE INDEX idx_student_module_registrations_module
    ON student_module_registrations(module_id);

CREATE INDEX idx_student_module_registrations_created_by
    ON student_module_registrations(created_by);
