-- 018_phone_built_reminders.sql
-- Whether the app on the user's phone shows reminders itself, with buttons.
-- Older versions ignore the message that this needs, so they keep the old one.

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS phone_builds_reminders BOOLEAN NOT NULL DEFAULT FALSE;
