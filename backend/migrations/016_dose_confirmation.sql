-- 016_dose_confirmation.sql
-- Who confirmed a dose, and how. Both are unknown for doses confirmed before this.

ALTER TABLE medication_logs
    ADD COLUMN IF NOT EXISTS confirmed_by UUID REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS confirmation_method VARCHAR(20)
        CHECK (confirmation_method IN ('VOICE', 'CAREGIVER'));
