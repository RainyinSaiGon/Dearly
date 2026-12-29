package notification

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"log"
	"time"

	"firebase.google.com/go/v4/messaging"
	"github.com/dearly/backend/pkg/appclock"
	"github.com/dearly/backend/pkg/events"
	"github.com/dearly/backend/pkg/pushtoken"
)

// The Android app creates channels with these IDs.
const (
	reminderChannel = "medication_reminders"
	familyChannel   = "family_updates"
)

// Names under which handled events are stored in processed_events. Alerts are
// stored per caregiver, so that a retry reaches only those who were missed.
const (
	workerConsumer = "notification-worker"
	caregiverAlert = "caregiver-alert:"
)

// The Firebase client also retries short outages itself.
var retryDelays = []time.Duration{5 * time.Second, 30 * time.Second, 2 * time.Minute, 5 * time.Minute}

type Service struct {
	db        *sql.DB
	messaging *messaging.Client
	location  *time.Location
	wait      func(context.Context, time.Duration) error
}

func NewService(db *sql.DB, messagingClient *messaging.Client) *Service {
	return &Service{db: db, messaging: messagingClient, location: appclock.LocationFromEnv(), wait: wait}
}

func (s *Service) RegisterToken(ctx context.Context, userID, token string, buildsReminders bool) error {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	if err := pushtoken.Assign(ctx, tx, userID, token, buildsReminders); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Service) List(ctx context.Context, userID string) ([]map[string]any, error) {
	rows, err := s.db.QueryContext(ctx, `
		SELECT ml.id::text, m.name, ml.scheduled_time, ml.status
		FROM medication_logs ml
		JOIN medications m ON m.id=ml.medication_id
		WHERE m.elder_id=$1 AND ml.scheduled_time >= NOW()-INTERVAL '24 hours'
		ORDER BY ml.scheduled_time DESC LIMIT 100`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	items := make([]map[string]any, 0)
	for rows.Next() {
		var id, name, status string
		var scheduled time.Time
		if err := rows.Scan(&id, &name, &scheduled, &status); err != nil {
			return nil, err
		}
		items = append(items, map[string]any{
			"id": id, "type": "MEDICATION_REMINDER", "title": name,
			"scheduled_time": scheduled.UTC().Format(time.RFC3339), "status": status,
		})
	}
	return items, rows.Err()
}

func (s *Service) SendMedicationReminder(ctx context.Context, elderID, medicationID, medName string, scheduled time.Time) error {
	var token sql.NullString
	var buildsReminders bool
	if err := s.db.QueryRowContext(ctx, `
		SELECT fcm_token, phone_builds_reminders FROM users WHERE id=$1`, elderID).Scan(&token, &buildsReminders); err != nil {
		return err
	}
	if !token.Valid || token.String == "" {
		return nil
	}
	message := s.reminderMessage(token.String, medicationID, medName, scheduled)
	if buildsReminders {
		message = phoneBuiltMessage(message)
	}
	return s.send(ctx, elderID, message)
}

func (s *Service) reminderMessage(token, medicationID, medName string, scheduled time.Time) *messaging.Message {
	return &messaging.Message{
		Token: token,
		Notification: &messaging.Notification{
			Title: "Đến giờ uống thuốc",
			Body:  fmt.Sprintf("%s — %s", medName, scheduled.In(s.location).Format("15:04")),
		},
		Data: map[string]string{
			"action": "MEDICATION_REMINDER", "medication_id": medicationID,
			"scheduled_time": scheduled.UTC().Format(time.RFC3339),
		},
		Android: androidConfig(reminderChannel),
	}
}

// phoneBuiltMessage moves the text into the data. Android then hands the message
// to the app instead of showing it itself, and the app can add buttons.
func phoneBuiltMessage(message *messaging.Message) *messaging.Message {
	message.Data["title"] = message.Notification.Title
	message.Data["body"] = message.Notification.Body
	message.Notification = nil
	message.Android = &messaging.AndroidConfig{Priority: "high"}
	return message
}

func androidConfig(channel string) *messaging.AndroidConfig {
	return &messaging.AndroidConfig{
		Priority:     "high",
		Notification: &messaging.AndroidNotification{ChannelID: channel},
	}
}

// SendToCaregivers alerts every linked caregiver once per event, except the one
// who caused it, if any. It returns an
// error if any alert should be tried again; those already sent are skipped then.
func (s *Service) SendToCaregivers(ctx context.Context, eventID, elderID, exceptID, message string) error {
	rows, err := s.db.QueryContext(ctx, `
		SELECT u.id::text, u.fcm_token FROM users u
		JOIN caregiver_elder_links l ON l.caregiver_id=u.id
		WHERE l.elder_id=$1 AND u.fcm_token IS NOT NULL AND u.id::text <> $4
		  AND NOT EXISTS (
		    SELECT 1 FROM processed_events
		    WHERE consumer_name=$2 || u.id::text AND event_id=$3)
		ORDER BY u.id`, elderID, caregiverAlert, eventID, exceptID)
	if err != nil {
		return err
	}
	defer rows.Close()
	type caregiver struct{ id, token string }
	var caregivers []caregiver
	for rows.Next() {
		var item caregiver
		if err := rows.Scan(&item.id, &item.token); err != nil {
			return err
		}
		caregivers = append(caregivers, item)
	}
	if err := rows.Err(); err != nil {
		return err
	}
	var failures []error
	for _, item := range caregivers {
		err := s.send(ctx, item.id, &messaging.Message{
			Token:        item.token,
			Notification: &messaging.Notification{Title: "Dearly", Body: message},
			Data:         map[string]string{"action": "ELDER_STATUS", "elder_id": elderID},
			Android:      androidConfig(familyChannel),
		})
		if messaging.IsInvalidArgument(err) {
			// Firebase will refuse this message every time.
			log.Printf("alert caregiver %s: %v", item.id, err)
			err = nil
		}
		if err == nil {
			err = s.markProcessed(ctx, caregiverAlert+item.id, eventID)
		}
		if err != nil {
			failures = append(failures, fmt.Errorf("alert caregiver %s: %w", item.id, err))
		}
	}
	return errors.Join(failures...)
}

// send forgets the token of a phone that Firebase no longer knows, which is not
// an error: there is nobody to deliver to.
func (s *Service) send(ctx context.Context, userID string, message *messaging.Message) error {
	_, err := s.messaging.Send(ctx, message)
	if messaging.IsUnregistered(err) || messaging.IsSenderIDMismatch(err) {
		return pushtoken.Release(ctx, s.db, userID, message.Token)
	}
	return err
}

func (s *Service) markProcessed(ctx context.Context, consumer, eventID string) error {
	_, err := s.db.ExecContext(ctx, `
		INSERT INTO processed_events(consumer_name,event_id) VALUES($1,$2)
		ON CONFLICT DO NOTHING`, consumer, eventID)
	return err
}

// DispatchDueReminders also reminds of snoozed doses, naming their original time:
// together with the medication, it identifies the dose to confirm.
func (s *Service) DispatchDueReminders(ctx context.Context) error {
	rows, err := s.db.QueryContext(ctx, `
		SELECT ml.id::text, m.elder_id::text, m.id::text, m.name, ml.scheduled_time
		FROM medication_logs ml
		JOIN medications m ON m.id=ml.medication_id
		WHERE ml.status IN ('PENDING','SNOOZED')
		  AND ml.notification_sent_at IS NULL
		  AND COALESCE(ml.snoozed_until, ml.scheduled_time) <= NOW()
		  AND COALESCE(ml.snoozed_until, ml.scheduled_time) > NOW()-INTERVAL '24 hours'
		ORDER BY COALESCE(ml.snoozed_until, ml.scheduled_time)
		LIMIT 100`)
	if err != nil {
		return err
	}
	defer rows.Close()
	type reminder struct {
		logID, elderID, medicationID, name string
		scheduled                          time.Time
	}
	var reminders []reminder
	for rows.Next() {
		var item reminder
		if err := rows.Scan(&item.logID, &item.elderID, &item.medicationID, &item.name, &item.scheduled); err != nil {
			return err
		}
		reminders = append(reminders, item)
	}
	for _, item := range reminders {
		if err := s.SendMedicationReminder(ctx, item.elderID, item.medicationID, item.name, item.scheduled); err != nil {
			log.Printf("send medication reminder %s: %v", item.logID, err)
			continue
		}
		_, _ = s.db.ExecContext(ctx, `UPDATE medication_logs SET notification_sent_at=NOW() WHERE id=$1`, item.logID)
	}
	return rows.Err()
}

// DispatchMissedDoseAlerts tells caregivers about missed doses, once per dose.
// A failed alert is tried again on the next call, for up to a day.
func (s *Service) DispatchMissedDoseAlerts(ctx context.Context) error {
	rows, err := s.db.QueryContext(ctx, `
		SELECT ml.id::text, u.id::text, u.name, m.name, ml.scheduled_time
		FROM medication_logs ml
		JOIN medications m ON m.id=ml.medication_id
		JOIN users u ON u.id=m.elder_id
		WHERE ml.status='MISSED' AND ml.missed_alert_sent_at IS NULL
		  AND ml.scheduled_time > NOW()-INTERVAL '24 hours'
		ORDER BY ml.scheduled_time
		LIMIT 100`)
	if err != nil {
		return err
	}
	defer rows.Close()
	type missedDose struct {
		logID, elderID, elderName, medName string
		scheduled                          time.Time
	}
	var doses []missedDose
	for rows.Next() {
		var item missedDose
		if err := rows.Scan(&item.logID, &item.elderID, &item.elderName, &item.medName, &item.scheduled); err != nil {
			return err
		}
		doses = append(doses, item)
	}
	if err := rows.Err(); err != nil {
		return err
	}
	var failures []error
	for _, item := range doses {
		message := fmt.Sprintf("%s chưa xác nhận uống %s lúc %s",
			item.elderName, item.medName, item.scheduled.In(s.location).Format("15:04"))
		// The dose is the event, so a caregiver who was alerted is not alerted again.
		err := s.SendToCaregivers(ctx, item.logID, item.elderID, "", message)
		if err == nil {
			_, err = s.db.ExecContext(ctx, `UPDATE medication_logs SET missed_alert_sent_at=NOW() WHERE id=$1`, item.logID)
		}
		if err != nil {
			failures = append(failures, fmt.Errorf("missed dose %s: %w", item.logID, err))
		}
	}
	return errors.Join(failures...)
}

// HandleWithRetry handles an event, repeating it after temporary failures. It
// returns an error only when ctx ends, so that the event is read again later.
func (s *Service) HandleWithRetry(ctx context.Context, event events.Event) error {
	for attempt := 0; ; attempt++ {
		err := s.HandleEvent(ctx, event)
		if err == nil {
			return nil
		}
		log.Printf("handle event %s: %v", event.ID, err)
		if attempt == len(retryDelays) {
			log.Printf("give up on event %s", event.ID)
			return nil
		}
		if err := s.wait(ctx, retryDelays[attempt]); err != nil {
			return err
		}
	}
}

func wait(ctx context.Context, delay time.Duration) error {
	select {
	case <-ctx.Done():
		return ctx.Err()
	case <-time.After(delay):
		return nil
	}
}

func takenMessage(medName, method, confirmedByName string) string {
	if method == "CAREGIVER" {
		return fmt.Sprintf("%s đã xác nhận liều %s", confirmedByName, medName)
	}
	return fmt.Sprintf("Đã uống %s", medName)
}

func (s *Service) HandleEvent(ctx context.Context, event events.Event) error {
	var exists bool
	if err := s.db.QueryRowContext(ctx, `
		SELECT EXISTS(SELECT 1 FROM processed_events WHERE consumer_name=$1 AND event_id=$2)`,
		workerConsumer, event.ID).Scan(&exists); err != nil {
		return err
	}
	if exists {
		return nil
	}
	if event.Type == "medication.taken" {
		var payload struct {
			ElderID            string `json:"elder_id"`
			MedicationName     string `json:"medication_name"`
			ConfirmedBy        string `json:"confirmed_by"`
			ConfirmedByName    string `json:"confirmed_by_name"`
			ConfirmationMethod string `json:"confirmation_method"`
		}
		if err := json.Unmarshal(event.Data, &payload); err != nil {
			// Reading it again would not help.
			log.Printf("decode event %s: %v", event.ID, err)
		} else if err := s.SendToCaregivers(ctx, event.ID, payload.ElderID, payload.ConfirmedBy,
			takenMessage(payload.MedicationName, payload.ConfirmationMethod, payload.ConfirmedByName)); err != nil {
			return err
		}
	}
	return s.markProcessed(ctx, workerConsumer, event.ID)
}
