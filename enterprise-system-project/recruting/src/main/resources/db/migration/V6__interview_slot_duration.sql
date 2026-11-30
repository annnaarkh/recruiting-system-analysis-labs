ALTER TABLE interview_slot
    ADD COLUMN duration_minutes integer NOT NULL DEFAULT 30,
    ADD CONSTRAINT ck_interview_slot_duration_positive CHECK (duration_minutes > 0);
