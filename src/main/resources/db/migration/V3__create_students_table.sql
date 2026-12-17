
CREATE TABLE students (
                          id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

                          registration_number VARCHAR(11) NOT NULL,
                          name_with_initials VARCHAR(150) NOT NULL,
                          full_name VARCHAR(200) NOT NULL,

                          university_email VARCHAR(254) NOT NULL,
                          phone_number VARCHAR(10) NOT NULL,

                          degree_programme_id BIGINT NOT NULL,
                          intake_academic_year VARCHAR(9) NOT NULL,

                          fourth_year_display_enabled BOOLEAN NOT NULL DEFAULT FALSE,

                          created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                          updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    -- Unique student information

                          CONSTRAINT uq_student_registration_number
                              UNIQUE (registration_number),

                          CONSTRAINT uq_student_university_email
                              UNIQUE (university_email),

                          CONSTRAINT uq_student_phone_number
                              UNIQUE (phone_number),

    -- Degree programme relationship

                          CONSTRAINT fk_student_degree_programme
                              FOREIGN KEY (degree_programme_id)
                                  REFERENCES degree_programmes(id)
                                  ON DELETE RESTRICT,

    -- Registration number format: BS/2021/078
    -- Student sequence must be between 001 and 300

                          CONSTRAINT chk_student_registration_number
                              CHECK (
                                  registration_number ~
                                  '^[A-Z]{2}/[0-9]{4}/(00[1-9]|0[1-9][0-9]|[12][0-9]{2}|300)$'
),

    -- Intake format: 2021/2022
    -- Second year must immediately follow first year

    CONSTRAINT chk_student_intake_academic_year
        CHECK (
            intake_academic_year ~ '^[0-9]{4}/[0-9]{4}$'
            AND
            SPLIT_PART(intake_academic_year, '/', 2)::INTEGER =
            SPLIT_PART(intake_academic_year, '/', 1)::INTEGER + 1
        ),

    -- Registration year must match the selected intake

    CONSTRAINT chk_student_registration_intake_match
        CHECK (
            SUBSTRING(registration_number FROM 4 FOR 4) =
            LEFT(intake_academic_year, 4)
        ),

    -- Student names cannot be empty

    CONSTRAINT chk_student_name_with_initials
        CHECK (
            LENGTH(TRIM(name_with_initials)) > 0
        ),

    CONSTRAINT chk_student_full_name
        CHECK (
            LENGTH(TRIM(full_name)) > 0
        ),

    -- University email validation

    CONSTRAINT chk_student_university_email
        CHECK (
            university_email ~
            '^[a-z0-9._%+-]+@stu\.kln\.ac\.lk$'
        ),

    -- Sri Lankan mobile number validation

    CONSTRAINT chk_student_phone_number
        CHECK (
            phone_number ~ '^07[0-9]{8}$'
        )
);

-- Index for filtering students by programme and intake

CREATE INDEX idx_students_programme_intake
    ON students(degree_programme_id, intake_academic_year);

-- Index for filtering students by intake alone

CREATE INDEX idx_students_intake_academic_year
    ON students(intake_academic_year);
