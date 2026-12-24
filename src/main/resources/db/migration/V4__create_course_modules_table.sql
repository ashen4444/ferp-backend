CREATE TABLE course_modules (
    module_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    module_code VARCHAR(10) NOT NULL,
    module_name VARCHAR(200) NOT NULL,
    year_of_study SMALLINT NOT NULL,
    semester SMALLINT NOT NULL,
    credit_value SMALLINT NOT NULL,
    ever_assigned BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_course_modules_module_code UNIQUE (module_code),
    CONSTRAINT chk_course_modules_module_code
        CHECK (module_code ~ '^[A-Z]{4} [1-4][12][0-9]{2}[1-9]$'),
    CONSTRAINT chk_course_modules_module_name
        CHECK (LENGTH(TRIM(module_name)) > 0),
    CONSTRAINT chk_course_modules_year_of_study
        CHECK (year_of_study BETWEEN 1 AND 4),
    CONSTRAINT chk_course_modules_semester
        CHECK (semester BETWEEN 1 AND 2),
    CONSTRAINT chk_course_modules_credit_value
        CHECK (credit_value BETWEEN 1 AND 9),
    CONSTRAINT chk_course_modules_code_year
        CHECK (SUBSTRING(module_code FROM 6 FOR 1) = year_of_study::TEXT),
    CONSTRAINT chk_course_modules_code_semester
        CHECK (SUBSTRING(module_code FROM 7 FOR 1) = semester::TEXT),
    CONSTRAINT chk_course_modules_code_credit
        CHECK (SUBSTRING(module_code FROM 10 FOR 1) = credit_value::TEXT)
);
