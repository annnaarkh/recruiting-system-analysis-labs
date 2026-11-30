ALTER TABLE applicant DROP COLUMN resume_id;
ALTER TABLE resume ALTER COLUMN content TYPE text;
ALTER TABLE vacancy ADD CONSTRAINT ck_vacancy_salary_nonnegative CHECK (salary >= 0);

-- Keep one owner link and use the same constraint names on both released V1 schemas and the Hibernate baseline.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'resume'::regclass AND conname = 'uk5d7qay6u1aglj2nhuopd9cabs'
    ) THEN
        ALTER TABLE resume RENAME CONSTRAINT uk5d7qay6u1aglj2nhuopd9cabs TO uq__resume__applicant_id;
        ALTER TABLE resume RENAME CONSTRAINT fkj7pdsby9no3pps67yw9y9yus3 TO fk__resume__applicant_id;
        ALTER TABLE vacancy RENAME CONSTRAINT fkeepnrqfc3aewgiwvmi0ywxs6b TO fk__vacancy__employer_id;
        ALTER TABLE vacancy_response RENAME CONSTRAINT fk4vic01wjoaj3h4jgpg788o40e TO fk__vacancy_response__applicant_id;
        ALTER TABLE vacancy_response RENAME CONSTRAINT fk32hd0x9b7aj1l5lksxaw9a0ge TO fk__vacancy_response__vacancy_id;
    END IF;
END $$;

DO $$
BEGIN
    IF EXISTS (SELECT lower(email) FROM users GROUP BY lower(email) HAVING count(*) > 1) THEN
        RAISE EXCEPTION 'Multiple accounts share a case-insensitive login; resolve conflicting addresses before migrating';
    END IF;
END $$;
UPDATE users SET email = lower(email) WHERE email <> lower(email);
ALTER TABLE users ADD CONSTRAINT ck_users_email_lowercase CHECK (email = lower(email));
