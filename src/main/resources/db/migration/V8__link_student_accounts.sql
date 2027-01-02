ALTER TABLE students
    ADD COLUMN user_account_id BIGINT;

ALTER TABLE students
    ADD CONSTRAINT uq_students_user_account UNIQUE (user_account_id);

ALTER TABLE students
    ADD CONSTRAINT fk_students_user_account FOREIGN KEY (user_account_id)
        REFERENCES users(id) ON DELETE RESTRICT;
