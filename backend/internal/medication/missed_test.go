package medication

import (
	"context"
	"net/http"
	"testing"
	"time"

	"github.com/dearly/backend/pkg/appclock"
)

// schedule moves the only dose to the given age and returns its new time.
func (f *doseFixture) schedule(t *testing.T, age time.Duration, createdBefore bool) string {
	t.Helper()
	scheduled := time.Now().Add(-age).UTC().Truncate(time.Second)
	created := scheduled.Add(time.Minute)
	if createdBefore {
		created = scheduled.Add(-time.Hour)
	}
	if _, err := f.db.Exec(`UPDATE medication_logs SET scheduled_time=$2, created_at=$3 WHERE id=$1`,
		f.dose.ID, scheduled, created); err != nil {
		t.Fatal(err)
	}
	return scheduled.Format(time.RFC3339)
}

func (f *doseFixture) markMissed(t *testing.T) string {
	t.Helper()
	if err := NewService(f.db, f.events).MarkMissedDoses(context.Background()); err != nil {
		t.Fatal(err)
	}
	status, _, _ := f.state(t)
	return status
}

func TestUnconfirmedDoseIsMissedAfterAnHour(t *testing.T) {
	for _, test := range []struct {
		name          string
		age           time.Duration
		createdBefore bool
		want          string
	}{
		{"within the hour", 59 * time.Minute, true, "PENDING"},
		{"after the hour", 61 * time.Minute, true, "MISSED"},
		{"created after its own time", 3 * time.Hour, false, "PENDING"},
	} {
		t.Run(test.name, func(t *testing.T) {
			dose := newDose(t)
			dose.schedule(t, test.age, test.createdBefore)
			if got := dose.markMissed(t); got != test.want {
				t.Errorf("status = %s, want %s", got, test.want)
			}
		})
	}
}

func TestSnoozedDoseIsMissedOnlyAfterItsReminder(t *testing.T) {
	dose := newDose(t)
	dose.schedule(t, 2*time.Hour, true)
	for _, test := range []struct{ snoozeEnded, want string }{{"5 minutes", "SNOOZED"}, {"11 minutes", "MISSED"}} {
		if _, err := dose.db.Exec(`UPDATE medication_logs SET status='SNOOZED', snoozed_until=NOW()-$1::interval`,
			test.snoozeEnded); err != nil {
			t.Fatal(err)
		}
		if got := dose.markMissed(t); got != test.want {
			t.Errorf("snooze ended %s ago: status = %s, want %s", test.snoozeEnded, got, test.want)
		}
	}
}

func TestMissedDoseCanBeConfirmedLate(t *testing.T) {
	dose := newDose(t)
	scheduled := dose.schedule(t, 2*time.Hour, true)
	if got := dose.markMissed(t); got != "MISSED" {
		t.Fatalf("status = %s", got)
	}
	if code := dose.post(t, dose.elder, "taken", scheduled); code != http.StatusNoContent {
		t.Fatalf("taken = %d", code)
	}
	if got := dose.markMissed(t); got != "TAKEN" {
		t.Errorf("status = %s, want TAKEN", got)
	}
	if len(dose.events.types) != 1 || dose.events.types[0] != "medication.taken" {
		t.Errorf("events = %v", dose.events.types)
	}
}

func TestEditingKeepsDosesWhoseTimeDidNotChange(t *testing.T) {
	dose := newDose(t)
	dayStart, _ := appclock.DayBounds(time.Now(), appclock.LocationFromEnv())
	if _, err := dose.db.Exec(`UPDATE medication_logs SET created_at=$1`, dayStart); err != nil {
		t.Fatal(err)
	}
	service := NewService(dose.db, dose.events)
	edit := func(slot string) DoseLog {
		t.Helper()
		medication, err := service.Update(context.Background(), dose.dose.MedicationID, dose.elder,
			Input{Name: "Renamed", FrequencyPerDay: 1, TimeSlots: []string{slot}})
		if err != nil {
			t.Fatal(err)
		}
		if len(medication.TodayLogs) != 1 {
			t.Fatalf("doses = %+v, want 1", medication.TodayLogs)
		}
		return medication.TodayLogs[0]
	}
	if got := edit("08:00"); got.ID != dose.dose.ID {
		t.Error("the dose was replaced although its time did not change")
	}
	if got := edit("09:00"); got.ID == dose.dose.ID {
		t.Error("the dose of the removed time was kept")
	}
}
