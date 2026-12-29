package medication

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"sort"
	"strings"
	"time"

	"github.com/dearly/backend/pkg/appclock"
	"github.com/dearly/backend/pkg/events"
	"github.com/lib/pq"
)

var (
	ErrNotFound     = errors.New("medication or dose not found")
	ErrAlreadyTaken = errors.New("dose is already taken")
)

// missedAfter is how long the elder has to confirm a dose. A snoozed dose also
// gets snoozeGrace after its reminder comes back.
const (
	missedAfter = 60 * time.Minute
	snoozeGrace = 10 * time.Minute
)

const (
	ConfirmedByVoice     = "VOICE"
	ConfirmedByCaregiver = "CAREGIVER"
	ConfirmedByPIN       = "PIN"
)

// Confirmation says who confirmed a dose, and how.
type Confirmation struct {
	UserID string
	Method string
}

type DoseLog struct {
	ID             string  `json:"id"`
	MedicationID   string  `json:"medication_id"`
	MedicationName string  `json:"medication_name"`
	ScheduledTime  string  `json:"scheduled_time"`
	Status         string  `json:"status"`
	TakenAt        *string `json:"taken_at,omitempty"`
}

type Medication struct {
	ID              string    `json:"id"`
	ElderID         string    `json:"elder_id"`
	Name            string    `json:"name"`
	Dosage          string    `json:"dosage"`
	FrequencyPerDay int       `json:"frequency_per_day"`
	TimeSlots       []string  `json:"time_slots"`
	Notes           *string   `json:"notes,omitempty"`
	TodayLogs       []DoseLog `json:"today_logs"`
}

type Input struct {
	ElderID         string   `json:"elder_id"`
	Name            string   `json:"name" binding:"required"`
	Dosage          string   `json:"dosage"`
	FrequencyPerDay int      `json:"frequency_per_day" binding:"required"`
	TimeSlots       []string `json:"time_slots" binding:"required"`
	Notes           *string  `json:"notes"`
}

type Service struct {
	db       *sql.DB
	events   events.Publisher
	location *time.Location
}

func NewService(db *sql.DB, publisher events.Publisher) *Service {
	return &Service{db: db, events: publisher, location: appclock.LocationFromEnv()}
}

func (s *Service) List(ctx context.Context, elderID string) ([]Medication, error) {
	if err := s.EnsureDoseLogs(ctx, elderID, 1); err != nil {
		return nil, fmt.Errorf("ensure medication logs: %w", err)
	}
	rows, err := s.db.QueryContext(ctx, `
		SELECT id::text, elder_id::text, name, COALESCE(dosage,''), frequency_per_day,
		       time_slots, notes
		FROM medications WHERE elder_id=$1 ORDER BY name`, elderID)
	if err != nil {
		return nil, fmt.Errorf("list medications: %w", err)
	}
	defer rows.Close()
	medications := make([]Medication, 0)
	for rows.Next() {
		var medication Medication
		var slotsJSON []byte
		if err := rows.Scan(&medication.ID, &medication.ElderID, &medication.Name, &medication.Dosage,
			&medication.FrequencyPerDay, &slotsJSON, &medication.Notes); err != nil {
			return nil, err
		}
		if err := json.Unmarshal(slotsJSON, &medication.TimeSlots); err != nil {
			return nil, err
		}
		medications = append(medications, medication)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	// The rows are finished, so this does not hold a second connection.
	if err := s.loadTodayLogs(ctx, medications); err != nil {
		return nil, fmt.Errorf("list medication logs: %w", err)
	}
	return medications, nil
}

func (s *Service) Create(ctx context.Context, elderID string, input Input) (*Medication, error) {
	if err := validate(&input); err != nil {
		return nil, err
	}
	slotsJSON, _ := json.Marshal(input.TimeSlots)
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return nil, err
	}
	defer tx.Rollback()

	var medication Medication
	err = tx.QueryRowContext(ctx, `
		INSERT INTO medications(elder_id, name, dosage, frequency_per_day, time_slots, notes)
		VALUES($1,$2,NULLIF($3,''),$4,$5,$6)
		RETURNING id::text, elder_id::text, name, COALESCE(dosage,''), frequency_per_day, notes`,
		elderID, input.Name, input.Dosage, input.FrequencyPerDay, slotsJSON, input.Notes,
	).Scan(&medication.ID, &medication.ElderID, &medication.Name, &medication.Dosage,
		&medication.FrequencyPerDay, &medication.Notes)
	if err != nil {
		return nil, fmt.Errorf("create medication: %w", err)
	}
	medication.TimeSlots = input.TimeSlots
	if err := s.createTodayLogs(ctx, tx, medication); err != nil {
		return nil, err
	}
	if err := tx.Commit(); err != nil {
		return nil, err
	}
	medication.TodayLogs, _ = s.todayLogs(ctx, medication)
	_ = s.events.Publish(ctx, "medication.created", medication.ID, medication)
	return &medication, nil
}

func (s *Service) Update(ctx context.Context, medicationID, elderID string, input Input) (*Medication, error) {
	if err := validate(&input); err != nil {
		return nil, err
	}
	slotsJSON, _ := json.Marshal(input.TimeSlots)
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return nil, err
	}
	defer tx.Rollback()
	var medication Medication
	err = tx.QueryRowContext(ctx, `
		UPDATE medications SET name=$3, dosage=NULLIF($4,''), frequency_per_day=$5,
			time_slots=$6, notes=$7, updated_at=NOW()
		WHERE id=$1 AND elder_id=$2
		RETURNING id::text, elder_id::text, name, COALESCE(dosage,''), frequency_per_day, notes`,
		medicationID, elderID, input.Name, input.Dosage, input.FrequencyPerDay, slotsJSON, input.Notes,
	).Scan(&medication.ID, &medication.ElderID, &medication.Name, &medication.Dosage,
		&medication.FrequencyPerDay, &medication.Notes)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, ErrNotFound
	}
	if err != nil {
		return nil, err
	}
	medication.TimeSlots = input.TimeSlots
	dayStart, _ := appclock.DayBounds(time.Now(), s.location)
	// Doses whose time did not change stay, so that they can still become missed.
	if _, err := tx.ExecContext(ctx, `
		DELETE FROM medication_logs
		WHERE medication_id=$1 AND scheduled_time >= $2
		  AND status IN ('PENDING','SNOOZED')
		  AND (scheduled_time AT TIME ZONE $3)::time <> ALL($4::time[])`,
		medicationID, dayStart, s.location.String(), pq.Array(input.TimeSlots)); err != nil {
		return nil, err
	}
	if err := s.createTodayLogs(ctx, tx, medication); err != nil {
		return nil, err
	}
	if err := tx.Commit(); err != nil {
		return nil, err
	}
	medication.TodayLogs, _ = s.todayLogs(ctx, medication)
	_ = s.events.Publish(ctx, "medication.updated", medication.ID, medication)
	return &medication, nil
}

func (s *Service) Delete(ctx context.Context, medicationID, elderID string) error {
	result, err := s.db.ExecContext(ctx, `DELETE FROM medications WHERE id=$1 AND elder_id=$2`, medicationID, elderID)
	if err != nil {
		return err
	}
	count, _ := result.RowsAffected()
	if count == 0 {
		return ErrNotFound
	}
	_ = s.events.Publish(ctx, "medication.deleted", medicationID, map[string]string{"elder_id": elderID})
	return nil
}

// MarkTaken confirms a dose of the schedule. Confirming it again changes nothing.
func (s *Service) MarkTaken(ctx context.Context, medicationID, elderID, scheduledTime string, by Confirmation) error {
	scheduled, err := time.Parse(time.RFC3339, scheduledTime)
	if err != nil {
		return errors.New("scheduled_time must be RFC3339")
	}
	var medName, confirmedByName string
	err = s.db.QueryRowContext(ctx, `
		UPDATE medication_logs ml SET status='TAKEN', taken_at=NOW(), snoozed_until=NULL,
			confirmed_by=$4, confirmation_method=$5
		FROM medications m
		WHERE ml.medication_id=m.id AND m.id=$1 AND m.elder_id=$2 AND ml.scheduled_time=$3
		  AND ml.status<>'TAKEN'
		RETURNING m.name, (SELECT name FROM users WHERE id=$4)`,
		medicationID, elderID, scheduled, by.UserID, by.Method,
	).Scan(&medName, &confirmedByName)
	if errors.Is(err, sql.ErrNoRows) {
		return s.requireDose(ctx, medicationID, elderID, scheduled)
	}
	if err != nil {
		return err
	}
	_ = s.events.Publish(ctx, "medication.taken", medicationID, map[string]any{
		"medication_id": medicationID, "medication_name": medName,
		"elder_id": elderID, "scheduled_time": scheduled,
		"confirmed_by": by.UserID, "confirmed_by_name": confirmedByName,
		"confirmation_method": by.Method,
	})
	return nil
}

func (s *Service) Snooze(ctx context.Context, medicationID, elderID, scheduledTime string) error {
	scheduled, err := time.Parse(time.RFC3339, scheduledTime)
	if err != nil {
		return errors.New("scheduled_time must be RFC3339")
	}
	result, err := s.db.ExecContext(ctx, `
		UPDATE medication_logs ml SET status='SNOOZED', snoozed_until=NOW()+INTERVAL '10 minutes',
			notification_sent_at=NULL
		FROM medications m
		WHERE ml.medication_id=m.id AND m.id=$1 AND m.elder_id=$2 AND ml.scheduled_time=$3
		  AND ml.status<>'TAKEN'`,
		medicationID, elderID, scheduled,
	)
	if err != nil {
		return err
	}
	count, err := result.RowsAffected()
	if err != nil {
		return err
	}
	if count == 0 {
		if err := s.requireDose(ctx, medicationID, elderID, scheduled); err != nil {
			return err
		}
		return ErrAlreadyTaken
	}
	_ = s.events.Publish(ctx, "medication.snoozed", medicationID, map[string]any{
		"medication_id": medicationID, "elder_id": elderID, "scheduled_time": scheduled,
	})
	return nil
}

// requireDose returns ErrNotFound unless the elder has this dose.
func (s *Service) requireDose(ctx context.Context, medicationID, elderID string, scheduled time.Time) error {
	var exists bool
	if err := s.db.QueryRowContext(ctx, `
		SELECT EXISTS(
			SELECT 1 FROM medication_logs ml JOIN medications m ON m.id=ml.medication_id
			WHERE m.id=$1 AND m.elder_id=$2 AND ml.scheduled_time=$3)`,
		medicationID, elderID, scheduled,
	).Scan(&exists); err != nil {
		return err
	}
	if !exists {
		return ErrNotFound
	}
	return nil
}

func (s *Service) createTodayLogs(ctx context.Context, tx *sql.Tx, medication Medication) error {
	now := time.Now().In(s.location)
	for _, slot := range medication.TimeSlots {
		scheduled, err := time.ParseInLocation("15:04", slot, s.location)
		if err != nil {
			return err
		}
		at := time.Date(now.Year(), now.Month(), now.Day(), scheduled.Hour(), scheduled.Minute(), 0, 0, s.location)
		if _, err := tx.ExecContext(ctx, `
			INSERT INTO medication_logs(medication_id, scheduled_time, status)
			VALUES($1,$2,'PENDING')
			ON CONFLICT(medication_id, scheduled_time) DO NOTHING`, medication.ID, at); err != nil {
			return err
		}
	}
	return nil
}

func (s *Service) EnsureDoseLogs(ctx context.Context, elderID string, daysAhead int) error {
	if daysAhead < 1 {
		return errors.New("daysAhead must be at least 1")
	}
	now := time.Now().In(s.location)
	lastDay := now.AddDate(0, 0, daysAhead-1)
	var elderFilter any
	if elderID != "" {
		elderFilter = elderID
	}
	_, err := s.db.ExecContext(ctx, `
		WITH dates AS (
			SELECT generate_series($2::date, $3::date, INTERVAL '1 day')::date AS local_date
		)
		INSERT INTO medication_logs(medication_id, scheduled_time, status)
		SELECT m.id,
		       (dates.local_date + slot.value::time) AT TIME ZONE $1,
		       'PENDING'
		FROM medications m
		CROSS JOIN dates
		CROSS JOIN LATERAL jsonb_array_elements_text(m.time_slots) AS slot(value)
		WHERE ($4::uuid IS NULL OR m.elder_id=$4::uuid)
		ON CONFLICT(medication_id, scheduled_time) DO NOTHING`,
		s.location.String(), now.Format("2006-01-02"), lastDay.Format("2006-01-02"), elderFilter,
	)
	return err
}

// MarkMissedDoses marks doses that were not confirmed in time. Doses created
// after their own time are left alone: nobody could have confirmed them then,
// for example when a medicine is added in the afternoon with a morning slot.
func (s *Service) MarkMissedDoses(ctx context.Context) error {
	now := time.Now()
	_, err := s.db.ExecContext(ctx, `
		UPDATE medication_logs SET status='MISSED', snoozed_until=NULL
		WHERE status IN ('PENDING','SNOOZED')
		  AND created_at <= scheduled_time
		  AND scheduled_time <= $1
		  AND (snoozed_until IS NULL OR snoozed_until <= $2)`,
		now.Add(-missedAfter), now.Add(-snoozeGrace))
	return err
}

func (s *Service) todayLogs(ctx context.Context, medication Medication) ([]DoseLog, error) {
	medications := []Medication{medication}
	err := s.loadTodayLogs(ctx, medications)
	return medications[0].TodayLogs, err
}

// loadTodayLogs fills in today's doses of all the medications with one query.
func (s *Service) loadTodayLogs(ctx context.Context, medications []Medication) error {
	ids := make([]string, len(medications))
	byID := make(map[string]*Medication, len(medications))
	for i := range medications {
		medications[i].TodayLogs = make([]DoseLog, 0)
		ids[i] = medications[i].ID
		byID[ids[i]] = &medications[i]
	}
	dayStart, dayEnd := appclock.DayBounds(time.Now(), s.location)
	rows, err := s.db.QueryContext(ctx, `
		SELECT id::text, medication_id::text, scheduled_time, status, taken_at
		FROM medication_logs
		WHERE medication_id = ANY($1::uuid[]) AND scheduled_time >= $2 AND scheduled_time < $3
		ORDER BY scheduled_time`, pq.Array(ids), dayStart, dayEnd)
	if err != nil {
		return err
	}
	defer rows.Close()
	for rows.Next() {
		var id, medicationID, status string
		var scheduled time.Time
		var takenAt sql.NullTime
		if err := rows.Scan(&id, &medicationID, &scheduled, &status, &takenAt); err != nil {
			return err
		}
		medication := byID[medicationID]
		log := DoseLog{ID: id, MedicationID: medication.ID, MedicationName: medication.Name,
			ScheduledTime: scheduled.UTC().Format(time.RFC3339), Status: status}
		if takenAt.Valid {
			value := takenAt.Time.UTC().Format(time.RFC3339)
			log.TakenAt = &value
		}
		medication.TodayLogs = append(medication.TodayLogs, log)
	}
	return rows.Err()
}

func validate(input *Input) error {
	input.Name = strings.TrimSpace(input.Name)
	if input.Name == "" {
		return errors.New("name is required")
	}
	if input.FrequencyPerDay < 1 || input.FrequencyPerDay > 12 || len(input.TimeSlots) != input.FrequencyPerDay {
		return errors.New("frequency_per_day must match time_slots length and be between 1 and 12")
	}
	seen := map[string]bool{}
	for _, slot := range input.TimeSlots {
		if _, err := time.Parse("15:04", slot); err != nil {
			return fmt.Errorf("invalid time slot %q; expected HH:mm", slot)
		}
		if seen[slot] {
			return fmt.Errorf("duplicate time slot %q", slot)
		}
		seen[slot] = true
	}
	sort.Strings(input.TimeSlots)
	return nil
}
