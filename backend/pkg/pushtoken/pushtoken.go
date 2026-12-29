// Package pushtoken keeps each phone's push token on at most one user.
package pushtoken

import (
	"context"
	"database/sql"
)

// Assign gives the token to the user and takes it from any other account.
// buildsReminders tells whether the app on that phone shows reminders itself.
func Assign(ctx context.Context, tx *sql.Tx, userID, token string, buildsReminders bool) error {
	if _, err := tx.ExecContext(ctx, `
		UPDATE users SET fcm_token=NULL, updated_at=NOW()
		WHERE fcm_token=$2 AND id<>$1`, userID, token); err != nil {
		return err
	}
	result, err := tx.ExecContext(ctx, `
		UPDATE users SET fcm_token=NULLIF($2,''), phone_builds_reminders=$3, updated_at=NOW()
		WHERE id=$1`, userID, token, buildsReminders)
	if err != nil {
		return err
	}
	if count, _ := result.RowsAffected(); count == 0 {
		return sql.ErrNoRows
	}
	return nil
}

// Release removes the token from the user, unless they have since registered
// another phone. An empty token removes whichever one is stored.
func Release(ctx context.Context, db *sql.DB, userID, token string) error {
	_, err := db.ExecContext(ctx, `
		UPDATE users SET fcm_token=NULL, updated_at=NOW()
		WHERE id=$1 AND fcm_token IS NOT NULL AND ($2='' OR fcm_token=$2)`, userID, token)
	return err
}
