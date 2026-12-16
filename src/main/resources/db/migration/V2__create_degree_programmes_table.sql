CREATE TABLE degree_programmes (
                                   id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

                                   programme_code VARCHAR(4) NOT NULL,

                                   programme_name VARCHAR(100) NOT NULL,

                                   duration_years SMALLINT NOT NULL,

                                   registration_prefix VARCHAR(2) NOT NULL,

                                   created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                   updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                   CONSTRAINT uq_degree_programme_code
                                       UNIQUE (programme_code),

                                   CONSTRAINT uq_registration_prefix
                                       UNIQUE (registration_prefix),

                                   CONSTRAINT chk_degree_programme_code
                                       CHECK (programme_code ~ '^[A-Z]{2,4}$'),

    CONSTRAINT chk_registration_prefix
        CHECK (registration_prefix ~ '^[A-Z]{2}$'),

    CONSTRAINT chk_degree_programme_duration
        CHECK (duration_years IN (3, 4))
);