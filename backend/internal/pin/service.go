// Package pin keeps the PIN with which elders confirm a dose when voice
// verification does not work.
package pin

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"regexp"
	"time"

	"golang.org/x/crypto/bcrypt"
)

const (
	maxFailedAttempts = 5
	lockDuration      = 15 * time.Minute
)

var (
	ErrInvalidFormat = errors.New("PIN must have four digits")
	ErrNotSet        = errors.New("PIN is not set")
	ErrWrong         = errors.New("PIN is wrong")
	ErrLocked        = errors.New("too many wrong PINs")
)

var format = regexp.MustCompile(`^[0-9]{4}$`)

type Service struct {
	db       *sql.DB
	hashCost int
}

func NewService(db *sql.DB) *Service { return &Service{db: db, hashCost: bcrypt.DefaultCost} }

func (s *Service) IsSet(ctx context.Context, userID string) (bool, error) {
	var set bool
	err := s.db.QueryRowContext(ctx, `SELECT EXISTS(SELECT 1 FROM elder_pins WHERE user_id=$1)`, userID).Scan(&set)
	if err != nil {
		return false, fmt.Errorf("read PIN status: %w", err)
	}
	return set, nil
}

// Verify checks the PIN and counts wrong ones.
func (s *Service) Verify(ctx context.Context, userID, pin string) error {
	return s.withAttempt(ctx, userID, pin, nil)
}

// Set stores the first PIN, or replaces it if current is the present one.
func (s *Service) Set(ctx context.Context, userID, current, pin string) error {
	if !format.MatchString(pin) {
		return ErrInvalidFormat
	}
	hash, err := bcrypt.GenerateFromPassword([]byte(pin), s.hashCost)
	if err != nil {
		return fmt.Errorf("hash PIN: %w", err)
	}
	result, err := s.db.ExecContext(ctx, `
		INSERT INTO elder_pins(user_id, pin_hash) VALUES($1,$2)
		ON CONFLICT (user_id) DO NOTHING`, userID, string(hash))
	if err != nil {
		return fmt.Errorf("store PIN: %w", err)
	}
	if rows, err := result.RowsAffected(); err != nil {
		return fmt.Errorf("store PIN: %w", err)
	} else if rows == 1 {
		return nil
	}
	return s.withAttempt(ctx, userID, current, func(tx *sql.Tx) error {
		_, err := tx.ExecContext(ctx, `UPDATE elder_pins SET pin_hash=$2, updated_at=NOW() WHERE user_id=$1`,
			userID, string(hash))
		return err
	})
}

// Remove forgets the PIN and any lock, so that the elder can set a new one.
func (s *Service) Remove(ctx context.Context, userID string) error {
	if _, err := s.db.ExecContext(ctx, `DELETE FROM elder_pins WHERE user_id=$1`, userID); err != nil {
		return fmt.Errorf("remove PIN: %w", err)
	}
	return nil
}

// withAttempt runs then if the PIN is right. The row stays locked meanwhile, so
// parallel requests cannot get more tries than allowed.
func (s *Service) withAttempt(ctx context.Context, userID, pin string, then func(*sql.Tx) error) error {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return fmt.Errorf("check PIN: %w", err)
	}
	defer tx.Rollback()
	var hash string
	var failed int
	var locked bool
	err = tx.QueryRowContext(ctx, `
		SELECT pin_hash, failed_attempts, COALESCE(locked_until > NOW(), FALSE)
		FROM elder_pins WHERE user_id=$1 FOR UPDATE`, userID).Scan(&hash, &failed, &locked)
	if errors.Is(err, sql.ErrNoRows) {
		return ErrNotSet
	}
	if err != nil {
		return fmt.Errorf("check PIN: %w", err)
	}
	if locked {
		return ErrLocked
	}
	var outcome error
	if bcrypt.CompareHashAndPassword([]byte(hash), []byte(pin)) != nil {
		outcome = ErrWrong
		if failed++; failed >= maxFailedAttempts {
			outcome, failed = ErrLocked, 0
		}
	} else {
		failed = 0
	}
	if _, err := tx.ExecContext(ctx, `
		UPDATE elder_pins SET failed_attempts=$2,
			locked_until=CASE WHEN $3::boolean THEN NOW()+($4 * INTERVAL '1 second') END
		WHERE user_id=$1`,
		userID, failed, outcome == ErrLocked, lockDuration.Seconds()); err != nil {
		return fmt.Errorf("record PIN attempt: %w", err)
	}
	if outcome == nil && then != nil {
		if err := then(tx); err != nil {
			return fmt.Errorf("change PIN: %w", err)
		}
	}
	if err := tx.Commit(); err != nil {
		return fmt.Errorf("record PIN attempt: %w", err)
	}
	return outcome
}
