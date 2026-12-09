CREATE TABLE users (
                       id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                       username VARCHAR(100) NOT NULL UNIQUE,
                       password_hash VARCHAR(255) NOT NULL,
                       role VARCHAR(30) NOT NULL,

                       is_active BOOLEAN NOT NULL DEFAULT FALSE,
                       must_change_password BOOLEAN NOT NULL DEFAULT TRUE,

                       created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                       activated_at TIMESTAMPTZ,
                       disabled_at TIMESTAMPTZ,

                       last_login_at TIMESTAMPTZ,
                       password_changed_at TIMESTAMPTZ,

                       CONSTRAINT chk_users_role CHECK (
                           role IN (
                                    'SYSTEM_ADMIN',
                                    'SENIOR_STAFF',
                                    'JUNIOR_STAFF',
                                    'STUDENT'
                               )
                           )
);