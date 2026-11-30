ALTER TABLE interview_booking ADD COLUMN duration_minutes integer;

UPDATE interview_booking AS booking
SET duration_minutes = slot.duration_minutes
FROM interview_slot AS slot
WHERE slot.id = booking.slot_id;

ALTER TABLE interview_booking
    ALTER COLUMN duration_minutes SET NOT NULL,
    ADD CONSTRAINT ck_interview_booking_duration_positive CHECK (duration_minutes > 0);
