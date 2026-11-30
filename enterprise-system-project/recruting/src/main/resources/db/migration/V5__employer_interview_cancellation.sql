ALTER TABLE interview_slot
    ADD COLUMN cancelled_at timestamptz;

ALTER TABLE interview_booking
    ADD COLUMN cancelled_by_employer boolean NOT NULL DEFAULT false,
    ADD CONSTRAINT ck_interview_booking_employer_cancellation
        CHECK (NOT cancelled_by_employer OR cancelled_at IS NOT NULL);
