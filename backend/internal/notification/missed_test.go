package notification

import (
	"context"
	"database/sql"
	"testing"
	"time"

	"github.com/dearly/backend/pkg/database/dbtest"
)

func addMissedDose(t *testing.T, db *sql.DB, elder string, age time.Duration) {
	t.Helper()
	if _, err := db.Exec(`
		WITH m AS (
			INSERT INTO medications(elder_id,name,frequency_per_day,time_slots)
			VALUES($1,'Amlodipine',1,'["08:00"]') RETURNING id)
		INSERT INTO medication_logs(medication_id,scheduled_time,status) SELECT id,$2,'MISSED' FROM m`,
		elder, time.Now().Add(-age)); err != nil {
		t.Fatal(err)
	}
}

func TestMissedDoseAlertsEachCaregiverOnce(t *testing.T) {
	service, db, fcm := newTestService(t, map[string]string{"busy": "INTERNAL"})
	elder, _ := addFamily(t, db, "first", "busy")
	dbtest.AddUser(t, db, "CAREGIVER", "stranger")
	addMissedDose(t, db, elder, 61*time.Minute)

	if err := service.DispatchMissedDoseAlerts(context.Background()); err == nil {
		t.Error("a failed alert must be reported")
	}
	delete(fcm.failures, "busy")
	for range 2 {
		if err := service.DispatchMissedDoseAlerts(context.Background()); err != nil {
			t.Fatal(err)
		}
	}
	// Snoozed after it was missed, and missed again.
	if _, err := db.Exec(`UPDATE medication_logs SET status='SNOOZED'`); err != nil {
		t.Fatal(err)
	}
	if _, err := db.Exec(`UPDATE medication_logs SET status='MISSED'`); err != nil {
		t.Fatal(err)
	}
	if err := service.DispatchMissedDoseAlerts(context.Background()); err != nil {
		t.Fatal(err)
	}

	for token, want := range map[string]int{"first": 1, "busy": 1, "stranger": 0} {
		if fcm.delivered[token] != want {
			t.Errorf("%s got %d alerts, want %d", token, fcm.delivered[token], want)
		}
	}
}

func TestOldMissedDoseIsNotAlerted(t *testing.T) {
	service, db, fcm := newTestService(t, nil)
	elder, _ := addFamily(t, db, "phone")
	addMissedDose(t, db, elder, 25*time.Hour)
	if err := service.DispatchMissedDoseAlerts(context.Background()); err != nil {
		t.Fatal(err)
	}
	if fcm.delivered["phone"] != 0 {
		t.Errorf("alerts = %d, want 0", fcm.delivered["phone"])
	}
}
