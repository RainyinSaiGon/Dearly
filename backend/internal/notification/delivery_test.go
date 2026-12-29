package notification

import (
	"context"
	"database/sql"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	firebase "firebase.google.com/go/v4"
	"github.com/dearly/backend/internal/auth"
	"github.com/dearly/backend/pkg/database/dbtest"
	"github.com/dearly/backend/pkg/events"
	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"google.golang.org/api/option"
)

// fakeFCM answers like Firebase: with the error set for a token, or success.
type fakeFCM struct {
	failures  map[string]string
	delivered map[string]int
	lastData  map[string]string
	// Whether Android itself would show the last message.
	lastShownByAndroid bool
	lastPriority       string
}

func (f *fakeFCM) RoundTrip(request *http.Request) (*http.Response, error) {
	var body struct {
		Message struct {
			Token        string            `json:"token"`
			Data         map[string]string `json:"data"`
			Notification *struct{}         `json:"notification"`
			Android      struct {
				Priority     string    `json:"priority"`
				Notification *struct{} `json:"notification"`
			} `json:"android"`
		} `json:"message"`
	}
	if err := json.NewDecoder(request.Body).Decode(&body); err != nil {
		return nil, err
	}
	status, reply := http.StatusOK, `{"name":"projects/test/messages/1"}`
	switch code := f.failures[body.Message.Token]; code {
	case "":
		f.delivered[body.Message.Token]++
		f.lastData = body.Message.Data
		f.lastShownByAndroid = body.Message.Notification != nil || body.Message.Android.Notification != nil
		f.lastPriority = body.Message.Android.Priority
	case "UNREGISTERED":
		status, reply = http.StatusNotFound, fcmError("NOT_FOUND", code)
	case "INVALID_ARGUMENT":
		status, reply = http.StatusBadRequest, fcmError(code, code)
	default:
		status, reply = http.StatusInternalServerError, fcmError(code, code)
	}
	return &http.Response{
		StatusCode: status, Header: http.Header{"Content-Type": {"application/json"}},
		Body: io.NopCloser(strings.NewReader(reply)), Request: request,
	}, nil
}

func fcmError(status, code string) string {
	return `{"error":{"status":"` + status + `","message":"failed","details":[{` +
		`"@type":"type.googleapis.com/google.firebase.fcm.v1.FcmError","errorCode":"` + code + `"}]}}`
}

func newTestService(t *testing.T, failures map[string]string) (*Service, *sql.DB, *fakeFCM) {
	t.Helper()
	db := dbtest.Open(t)
	fcm := &fakeFCM{failures: failures, delivered: map[string]int{}}
	app, err := firebase.NewApp(context.Background(), &firebase.Config{ProjectID: "test"},
		option.WithHTTPClient(&http.Client{Transport: fcm}))
	if err != nil {
		t.Fatal(err)
	}
	client, err := app.Messaging(context.Background())
	if err != nil {
		t.Fatal(err)
	}
	return NewService(db, client), db, fcm
}

func addFamily(t *testing.T, db *sql.DB, tokens ...string) (elder string, caregivers []string) {
	t.Helper()
	elder = dbtest.AddUser(t, db, "ELDER", "")
	for _, token := range tokens {
		id := dbtest.AddUser(t, db, "CAREGIVER", token)
		if _, err := db.Exec(`INSERT INTO caregiver_elder_links(caregiver_id,elder_id) VALUES($1,$2)`, id, elder); err != nil {
			t.Fatal(err)
		}
		caregivers = append(caregivers, id)
	}
	return elder, caregivers
}

func takenEvent(elder string) events.Event {
	return events.Event{
		ID: uuid.NewString(), Type: "medication.taken",
		Data: json.RawMessage(`{"elder_id":"` + elder + `","medication_name":"Amlodipine"}`),
	}
}

func TestDeadTokenIsClearedAndOthersAreAlerted(t *testing.T) {
	service, db, fcm := newTestService(t, map[string]string{"dead": "UNREGISTERED", "malformed": "INVALID_ARGUMENT"})
	elder, caregivers := addFamily(t, db, "dead", "malformed", "valid")

	if err := service.HandleEvent(context.Background(), takenEvent(elder)); err != nil {
		t.Fatal(err)
	}

	if fcm.delivered["valid"] != 1 {
		t.Errorf("valid phone got %d alerts, want 1", fcm.delivered["valid"])
	}
	if got := dbtest.PushToken(t, db, caregivers[0]); got != "" {
		t.Errorf("dead token was kept")
	}
}

func TestTemporaryFailureIsRetriedWithoutDuplicates(t *testing.T) {
	service, db, fcm := newTestService(t, map[string]string{"busy": "INTERNAL"})
	elder, caregivers := addFamily(t, db, "first", "busy", "last")
	event := takenEvent(elder)

	if err := service.HandleEvent(context.Background(), event); err == nil {
		t.Fatal("a temporary failure must be reported so that the worker retries")
	}
	delete(fcm.failures, "busy")
	for range 2 {
		if err := service.HandleEvent(context.Background(), event); err != nil {
			t.Fatal(err)
		}
	}

	for _, token := range []string{"first", "busy", "last"} {
		if fcm.delivered[token] != 1 {
			t.Errorf("%s got %d alerts, want 1", token, fcm.delivered[token])
		}
	}
	if got := dbtest.PushToken(t, db, caregivers[1]); got != "busy" {
		t.Errorf("token was removed after a temporary failure")
	}
}

func TestHandleWithRetryRepeatsUntilDelivered(t *testing.T) {
	service, db, fcm := newTestService(t, map[string]string{"busy": "INTERNAL"})
	elder, _ := addFamily(t, db, "busy")
	waits := 0
	service.wait = func(context.Context, time.Duration) error {
		if waits++; waits == 2 {
			delete(fcm.failures, "busy")
		}
		return nil
	}

	if err := service.HandleWithRetry(context.Background(), takenEvent(elder)); err != nil {
		t.Fatal(err)
	}
	if waits != 2 || fcm.delivered["busy"] != 1 {
		t.Errorf("waits = %d, alerts = %d", waits, fcm.delivered["busy"])
	}
}

func TestHandleWithRetryStopsOnShutdownAndGivesUp(t *testing.T) {
	service, db, _ := newTestService(t, map[string]string{"busy": "INTERNAL"})
	elder, _ := addFamily(t, db, "busy")

	service.wait = func(context.Context, time.Duration) error { return context.Canceled }
	if err := service.HandleWithRetry(context.Background(), takenEvent(elder)); err != context.Canceled {
		t.Errorf("shutdown error = %v", err)
	}
	waits := 0
	service.wait = func(context.Context, time.Duration) error { waits++; return nil }
	if err := service.HandleWithRetry(context.Background(), takenEvent(elder)); err != nil {
		t.Errorf("giving up must let the worker continue, got %v", err)
	}
	if waits != len(retryDelays) {
		t.Errorf("waits = %d", waits)
	}
}

func TestUnreadableEventIsSkipped(t *testing.T) {
	service, _, _ := newTestService(t, nil)
	event := events.Event{ID: uuid.NewString(), Type: "medication.taken", Data: json.RawMessage(`"broken"`)}
	if err := service.HandleEvent(context.Background(), event); err != nil {
		t.Fatal(err)
	}
}

func TestReminderClearsDeadToken(t *testing.T) {
	service, db, _ := newTestService(t, map[string]string{"dead": "UNREGISTERED"})
	elder := dbtest.AddUser(t, db, "ELDER", "dead")
	if err := service.SendMedicationReminder(context.Background(), elder, "medicine", "Amlodipine", time.Now()); err != nil {
		t.Fatal(err)
	}
	if got := dbtest.PushToken(t, db, elder); got != "" {
		t.Errorf("dead token was kept")
	}
}

func TestRegisterTokenTakesItFromPreviousUser(t *testing.T) {
	service, db, _ := newTestService(t, nil)
	previous := dbtest.AddUser(t, db, "ELDER", "phone")
	current := dbtest.AddUser(t, db, "CAREGIVER", "")

	for range 2 {
		if err := service.RegisterToken(context.Background(), current, "phone", true); err != nil {
			t.Fatal(err)
		}
	}

	if got := dbtest.PushToken(t, db, previous); got != "" {
		t.Errorf("previous user still has %q", got)
	}
	if got := dbtest.PushToken(t, db, current); got != "phone" {
		t.Errorf("current user has %q", got)
	}
}

func TestSnoozedReminderNamesTheOriginalDose(t *testing.T) {
	service, db, fcm := newTestService(t, nil)
	elder := dbtest.AddUser(t, db, "ELDER", "phone")
	scheduled := time.Now().Add(-20 * time.Minute).UTC().Truncate(time.Second)
	if _, err := db.Exec(`
		WITH m AS (
			INSERT INTO medications(elder_id,name,frequency_per_day,time_slots)
			VALUES($1,'Amlodipine',1,'["08:00"]') RETURNING id)
		INSERT INTO medication_logs(medication_id,scheduled_time,status,snoozed_until)
		SELECT id,$2,'SNOOZED',$2::timestamptz+INTERVAL '10 minutes' FROM m`, elder, scheduled); err != nil {
		t.Fatal(err)
	}

	for range 2 {
		if err := service.DispatchDueReminders(context.Background()); err != nil {
			t.Fatal(err)
		}
	}

	if fcm.delivered["phone"] != 1 {
		t.Fatalf("reminders = %d, want 1", fcm.delivered["phone"])
	}
	if got, want := fcm.lastData["scheduled_time"], scheduled.Format(time.RFC3339); got != want {
		t.Errorf("scheduled_time = %s, want %s", got, want)
	}
}

func TestConfirmingCaregiverIsNotAlerted(t *testing.T) {
	service, db, fcm := newTestService(t, nil)
	elder, caregivers := addFamily(t, db, "confirmer", "other")
	event := takenEvent(elder)
	event.Data = json.RawMessage(`{"elder_id":"` + elder + `","medication_name":"Amlodipine",` +
		`"confirmed_by":"` + caregivers[0] + `","confirmed_by_name":"Lan","confirmation_method":"CAREGIVER"}`)
	if err := service.HandleEvent(context.Background(), event); err != nil {
		t.Fatal(err)
	}
	if fcm.delivered["confirmer"] != 0 || fcm.delivered["other"] != 1 {
		t.Errorf("alerts = %v", fcm.delivered)
	}
	if got := takenMessage("Amlodipine", "CAREGIVER", "Lan"); got != "Lan đã xác nhận liều Amlodipine" {
		t.Errorf("message = %q", got)
	}
}

func TestReminderKindFollowsTheApp(t *testing.T) {
	service, db, fcm := newTestService(t, nil)
	elder := dbtest.AddUser(t, db, "ELDER", "")
	gin.SetMode(gin.TestMode)
	router := gin.New()
	router.Use(func(c *gin.Context) { c.Set(auth.ContextUserID, elder) })
	NewHandler(service).RegisterRoutes(router.Group("/notifications"))
	scheduled := time.Date(2026, 12, 29, 1, 0, 0, 0, time.UTC)
	for _, step := range []struct {
		name, body     string
		shownByAndroid bool
	}{
		{"old app", `{"fcm_token":"phone"}`, true},
		{"new app on the same phone", `{"fcm_token":"phone","builds_reminders":true}`, false},
		{"old app again", `{"fcm_token":"phone"}`, true},
	} {
		recorder := httptest.NewRecorder()
		router.ServeHTTP(recorder, httptest.NewRequest(http.MethodPost, "/notifications/register", strings.NewReader(step.body)))
		if recorder.Code != http.StatusNoContent {
			t.Fatalf("%s: register = %d", step.name, recorder.Code)
		}
		if err := service.SendMedicationReminder(context.Background(), elder, "medicine", "Amlodipine", scheduled); err != nil {
			t.Fatal(err)
		}
		if fcm.lastShownByAndroid != step.shownByAndroid || fcm.lastPriority != "high" {
			t.Errorf("%s: shown by Android = %v, priority %q", step.name, fcm.lastShownByAndroid, fcm.lastPriority)
		}
		if fcm.lastData["medication_id"] != "medicine" || fcm.lastData["scheduled_time"] != "2026-12-29T01:00:00Z" {
			t.Errorf("%s: data = %v", step.name, fcm.lastData)
		}
		if hasText := fcm.lastData["title"] != "" && strings.Contains(fcm.lastData["body"], "Amlodipine"); hasText == step.shownByAndroid {
			t.Errorf("%s: data = %v", step.name, fcm.lastData)
		}
	}
}
