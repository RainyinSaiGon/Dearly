package user

import (
	"context"
	"testing"

	"github.com/dearly/backend/pkg/database/dbtest"
)

func TestHealthStatusCountsMissedDoses(t *testing.T) {
	db := dbtest.Open(t)
	elder := dbtest.AddUser(t, db, "ELDER", "")
	if _, err := db.Exec(`
		WITH m AS (
			INSERT INTO medications(elder_id,name,frequency_per_day,time_slots)
			VALUES($1,'Amlodipine',4,'[]') RETURNING id)
		INSERT INTO medication_logs(medication_id,scheduled_time,status)
		SELECT m.id, NOW()-dose.seconds*INTERVAL '1 second', dose.status
		FROM m, (VALUES (0,'MISSED'),(1,'MISSED'),(2,'PENDING'),(3,'TAKEN')) AS dose(seconds,status)`, elder); err != nil {
		t.Fatal(err)
	}
	profile, err := NewService(db).GetByID(context.Background(), elder)
	if err != nil {
		t.Fatal(err)
	}
	if profile.MissedDosesCount != 2 || *profile.HealthStatusEffective != "WARNING" {
		t.Errorf("missed = %d, status = %s", profile.MissedDosesCount, *profile.HealthStatusEffective)
	}
}
