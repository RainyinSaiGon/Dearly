-- 017_elder_pins.sql
-- A PIN lets elders confirm a dose when voice verification does not work.

CREATE TABLE IF NOT EXISTS elder_pins (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    pin_hash VARCHAR(100) NOT NULL,
    failed_attempts INT NOT NULL DEFAULT 0,
    locked_until TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

ALTER TABLE medication_logs
    DROP CONSTRAINT IF EXISTS medication_logs_confirmation_method_check;
ALTER TABLE medication_logs
    ADD CONSTRAINT medication_logs_confirmation_method_check
        CHECK (confirmation_method IN ('VOICE', 'CAREGIVER', 'PIN'));
