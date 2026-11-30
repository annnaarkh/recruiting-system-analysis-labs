ALTER TABLE interview_slot
    ADD COLUMN booking_cutoff_minutes integer NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_interview_slot_booking_cutoff CHECK (booking_cutoff_minutes >= 0);
