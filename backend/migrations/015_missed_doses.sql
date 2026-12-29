-- 015_missed_doses.sql
-- The notification worker marks unconfirmed doses as missed and alerts caregivers once.

ALTER TABLE medication_logs DROP CONSTRAINT IF EXISTS medication_logs_status_check;
ALTER TABLE medication_logs ADD CONSTRAINT medication_logs_status_check
    CHECK (status IN ('TAKEN', 'PENDING', 'SNOOZED', 'MISSED'));

ALTER TABLE medication_logs
    ADD COLUMN IF NOT EXISTS missed_alert_sent_at TIMESTAMP WITH TIME ZONE;

-- Doses missed before this release: record them, but do not alert anyone now.
UPDATE medication_logs
SET status='MISSED', snoozed_until=NULL, missed_alert_sent_at=NOW()
WHERE status IN ('PENDING', 'SNOOZED')
  AND created_at <= scheduled_time
  AND scheduled_time <= NOW() - INTERVAL '60 minutes';
