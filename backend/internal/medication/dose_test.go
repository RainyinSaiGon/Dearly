package medication

import (
	"context"
	"database/sql"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/dearly/backend/internal/auth"
	"github.com/dearly/backend/internal/pin"
	"github.com/dearly/backend/pkg/database/dbtest"
	"github.com/gin-gonic/gin"
)

type recordingPublisher struct{ types []string }

func (p *recordingPublisher) Publish(_ context.Context, eventType, _ string, _ any) error {
	p.types = append(p.types, eventType)
	return nil
}

func (p *recordingPublisher) Close() error { return nil }

type fixedElder string

func (elder fixedElder) Resolve(*gin.Context, string) (string, error) { return string(elder), nil }

type acceptingGrantConsumer struct{}

func (acceptingGrantConsumer) ConsumeVerificationGrant(context.Context, string, string, string) error {
	return nil
}

type doseFixture struct {
	db     *sql.DB
	events *recordingPublisher
	elder  string
	dose   DoseLog
}

func newDose(t *testing.T) *doseFixture {
	t.Helper()
	db := dbtest.Open(t)
	fixture := &doseFixture{db: db, events: &recordingPublisher{}, elder: dbtest.AddUser(t, db, "ELDER", "")}
	medication, err := NewService(db, fixture.events).Create(context.Background(), fixture.elder, Input{
		Name: "Amlodipine", FrequencyPerDay: 1, TimeSlots: []string{"08:00"},
	})
	if err != nil {
		t.Fatal(err)
	}
	fixture.dose = medication.TodayLogs[0]
	fixture.events.types = nil
	return fixture
}

func (f *doseFixture) post(t *testing.T, elder, action, scheduledTime string) int {
	t.Helper()
	gin.SetMode(gin.TestMode)
	router := gin.New()
	router.Use(func(c *gin.Context) {
		c.Set(auth.ContextUserID, elder)
		c.Set(auth.ContextRole, "ELDER")
	})
	NewHandler(NewService(f.db, f.events), fixedElder(elder), acceptingGrantConsumer{}, pin.NewService(f.db)).RegisterRoutes(router.Group("/medications"))
	request := httptest.NewRequest(http.MethodPost, "/medications/"+f.dose.MedicationID+"/"+action,
		strings.NewReader(`{"scheduled_time":"`+scheduledTime+`"}`))
	recorder := httptest.NewRecorder()
	router.ServeHTTP(recorder, request)
	return recorder.Code
}

// state returns the status of the only dose, and fails if there are more.
func (f *doseFixture) state(t *testing.T) (status string, takenAt, snoozedUntil sql.NullTime) {
	t.Helper()
	var count int
	if err := f.db.QueryRow(`SELECT COUNT(*) FROM medication_logs`).Scan(&count); err != nil || count != 1 {
		t.Fatalf("doses = %d, want 1 (error %v)", count, err)
	}
	if err := f.db.QueryRow(`SELECT status, taken_at, snoozed_until FROM medication_logs WHERE id=$1`, f.dose.ID).
		Scan(&status, &takenAt, &snoozedUntil); err != nil {
		t.Fatal(err)
	}
	return status, takenAt, snoozedUntil
}

func TestTakenDoseCannotBeSnoozed(t *testing.T) {
	dose := newDose(t)
	if code := dose.post(t, dose.elder, "taken", dose.dose.ScheduledTime); code != http.StatusNoContent {
		t.Fatalf("taken = %d", code)
	}
	if code := dose.post(t, dose.elder, "snooze", dose.dose.ScheduledTime); code != http.StatusConflict {
		t.Errorf("snooze = %d, want 409", code)
	}
	if status, takenAt, _ := dose.state(t); status != "TAKEN" || !takenAt.Valid {
		t.Errorf("status = %s, taken at %v", status, takenAt)
	}
}

func TestUnknownDoseIsNotFoundAndNotCreated(t *testing.T) {
	dose := newDose(t)
	other := dbtest.AddUser(t, dose.db, "ELDER", "")
	for _, action := range []string{"taken", "snooze"} {
		if code := dose.post(t, dose.elder, action, "2031-01-01T08:00:00Z"); code != http.StatusNotFound {
			t.Errorf("%s at an unknown time = %d, want 404", action, code)
		}
		if code := dose.post(t, other, action, dose.dose.ScheduledTime); code != http.StatusNotFound {
			t.Errorf("%s by another elder = %d, want 404", action, code)
		}
	}
	if status, _, _ := dose.state(t); status != "PENDING" {
		t.Errorf("status = %s", status)
	}
	if len(dose.events.types) != 0 {
		t.Errorf("events = %v", dose.events.types)
	}
}

func TestSnoozedDoseCanBeConfirmed(t *testing.T) {
	dose := newDose(t)
	if code := dose.post(t, dose.elder, "snooze", dose.dose.ScheduledTime); code != http.StatusNoContent {
		t.Fatalf("snooze = %d", code)
	}
	if status, _, until := dose.state(t); status != "SNOOZED" || !until.Valid {
		t.Fatalf("status = %s, snoozed until %v", status, until)
	}
	if code := dose.post(t, dose.elder, "taken", dose.dose.ScheduledTime); code != http.StatusNoContent {
		t.Fatalf("taken = %d", code)
	}
	if status, _, until := dose.state(t); status != "TAKEN" || until.Valid {
		t.Errorf("status = %s, snoozed until %v", status, until)
	}
}

func TestConfirmingTwiceKeepsTheFirstTimeAndAlertsOnce(t *testing.T) {
	dose := newDose(t)
	dose.post(t, dose.elder, "taken", dose.dose.ScheduledTime)
	_, first, _ := dose.state(t)
	if code := dose.post(t, dose.elder, "taken", dose.dose.ScheduledTime); code != http.StatusNoContent {
		t.Errorf("second confirmation = %d, want 204", code)
	}
	if _, second, _ := dose.state(t); !second.Time.Equal(first.Time) {
		t.Errorf("taken at %v, want %v", second.Time, first.Time)
	}
	if len(dose.events.types) != 1 {
		t.Errorf("events = %v, want one", dose.events.types)
	}
}
