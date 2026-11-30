-- Two released V1 scripts differ only in the names of the same seven constraints.
DO $$
BEGIN
    IF to_regclass(format('%I.flyway_schema_history', current_schema())) IS NULL THEN
        RETURN;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM flyway_schema_history
        WHERE version = '1' AND type = 'SQL' AND script = 'V1__recruiting_baseline.sql'
          AND success AND checksum = -1777176366
    ) THEN
        RETURN;
    END IF;

    IF NOT EXISTS (
        SELECT * FROM (VALUES
            ('applicant', 'uq__applicant__resume_id', 'UNIQUE (resume_id)'),
            ('applicant', 'fk__applicant__resume_id', 'FOREIGN KEY (resume_id) REFERENCES resume(id)'),
            ('resume', 'uq__resume__applicant_id', 'UNIQUE (applicant_id)'),
            ('resume', 'fk__resume__applicant_id', 'FOREIGN KEY (applicant_id) REFERENCES applicant(id)'),
            ('vacancy', 'fk__vacancy__employer_id', 'FOREIGN KEY (employer_id) REFERENCES employer(id)'),
            ('vacancy_response', 'fk__vacancy_response__applicant_id', 'FOREIGN KEY (applicant_id) REFERENCES applicant(id)'),
            ('vacancy_response', 'fk__vacancy_response__vacancy_id', 'FOREIGN KEY (vacancy_id) REFERENCES vacancy(id)')
        ) AS expected(table_name, constraint_name, definition)
        EXCEPT
        SELECT t.relname::text, c.conname::text, pg_get_constraintdef(c.oid)
        FROM pg_constraint c JOIN pg_class t ON t.oid = c.conrelid
        WHERE t.relnamespace = current_schema()::regnamespace
    ) THEN
        UPDATE flyway_schema_history SET checksum = 1654988597
        WHERE version = '1' AND type = 'SQL' AND script = 'V1__recruiting_baseline.sql'
          AND success AND checksum = -1777176366;
    END IF;
END $$;
