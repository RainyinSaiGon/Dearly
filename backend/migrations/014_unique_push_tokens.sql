-- 014_unique_push_tokens.sql
-- A push token identifies one phone, so it belongs to at most one user.

UPDATE users SET fcm_token=NULL WHERE fcm_token='';

-- Keep each shared token for the account that changed most recently.
UPDATE users SET fcm_token=NULL
WHERE id IN (
    SELECT id FROM (
        SELECT id, ROW_NUMBER() OVER (
            PARTITION BY fcm_token ORDER BY updated_at DESC NULLS LAST, id
        ) AS position
        FROM users WHERE fcm_token IS NOT NULL
    ) ranked
    WHERE position > 1
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_users_fcm_token
    ON users(fcm_token)
    WHERE fcm_token IS NOT NULL;
