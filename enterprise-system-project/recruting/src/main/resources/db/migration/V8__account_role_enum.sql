CREATE TYPE account_role AS ENUM ('APPLICANT', 'EMPLOYER');

ALTER TABLE users DROP CONSTRAINT users_type_check;

ALTER TABLE users
    ALTER COLUMN type TYPE account_role
    USING (CASE type
        WHEN 0 THEN 'APPLICANT'::account_role
        WHEN 1 THEN 'EMPLOYER'::account_role
    END);
