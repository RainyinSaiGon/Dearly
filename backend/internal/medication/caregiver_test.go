package medication

import (
	"context"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/dearly/backend/internal/access"
	"github.com/dearly/backend/internal/auth"
	"github.com/dearly/backend/internal/pin"
	"github.com/dearly/backend/pkg/database/dbtest"
	"github.com/gin-gonic/gin"
)

// confirmAs confirms the dose with the real access rules and no valid grant.
func (f *doseFixture) confirmAs(t *testing.T, userID, role string) (code int, grantUsed bool) {
	t.Helper()
	return f.confirmWithPIN(t, userID, role, "")
}

func (f *doseFixture) confirmWithPIN(t *testing.T, userID, role, enteredPIN string) (code int, grantUsed bool) {
	t.Helper()
	gin.SetMode(gin.TestMode)
	router := gin.New()
	router.Use(func(c *gin.Context) {
		c.Set(auth.ContextUserID, userID)
		c.Set(auth.ContextRole, role)
	})
	grants := &rejectingGrantConsumer{}
	NewHandler(NewService(f.db, f.events), access.Resolver{DB: f.db}, grants, pin.NewService(f.db)).RegisterRoutes(router.Group("/medications"))
	recorder := httptest.NewRecorder()
	router.ServeHTTP(recorder, httptest.NewRequest(http.MethodPost, "/medications/"+f.dose.MedicationID+"/taken",
		strings.NewReader(`{"elder_id":"`+f.elder+`","scheduled_time":"`+f.dose.ScheduledTime+`","pin":"`+enteredPIN+`"}`)))
	return recorder.Code, grants.called
}

func (f *doseFixture) confirmation(t *testing.T) (method, by string) {
	t.Helper()
	if err := f.db.QueryRow(`SELECT COALESCE(confirmation_method,''), COALESCE(confirmed_by::text,'')
		FROM medication_logs WHERE id=$1`, f.dose.ID).Scan(&method, &by); err != nil {
		t.Fatal(err)
	}
	return method, by
}

func TestLinkedCaregiverConfirmsWithoutVoice(t *testing.T) {
	dose := newDose(t)
	caregiver := dbtest.AddUser(t, dose.db, "CAREGIVER", "")
	if _, err := dose.db.Exec(`INSERT INTO caregiver_elder_links(caregiver_id,elder_id) VALUES($1,$2)`,
		caregiver, dose.elder); err != nil {
		t.Fatal(err)
	}
	if code, grantUsed := dose.confirmAs(t, caregiver, "CAREGIVER"); code != http.StatusNoContent || grantUsed {
		t.Fatalf("taken = %d, grant used = %v", code, grantUsed)
	}
	if status, _, _ := dose.state(t); status != "TAKEN" {
		t.Errorf("status = %s", status)
	}
	if method, by := dose.confirmation(t); method != "CAREGIVER" || by != caregiver {
		t.Errorf("confirmed by %s with %s", by, method)
	}
}

func TestOthersCannotConfirmWithoutVoice(t *testing.T) {
	dose := newDose(t)
	stranger := dbtest.AddUser(t, dose.db, "CAREGIVER", "")
	otherElder := dbtest.AddUser(t, dose.db, "ELDER", "")
	for name, user := range map[string][2]string{
		"unlinked caregiver":   {stranger, "CAREGIVER"},
		"another elder":        {otherElder, "ELDER"},
		"elder without grant":  {dose.elder, "ELDER"},
		"user without a role":  {dose.elder, ""},
		"user of unknown role": {dose.elder, "ADMIN"},
	} {
		if code, _ := dose.confirmAs(t, user[0], user[1]); code != http.StatusForbidden {
			t.Errorf("%s: taken = %d, want 403", name, code)
		}
	}
	if status, _, _ := dose.state(t); status != "PENDING" {
		t.Errorf("status = %s", status)
	}
}

func TestVoiceConfirmationIsRecorded(t *testing.T) {
	dose := newDose(t)
	if code := dose.post(t, dose.elder, "taken", dose.dose.ScheduledTime); code != http.StatusNoContent {
		t.Fatalf("taken = %d", code)
	}
	if method, by := dose.confirmation(t); method != "VOICE" || by != dose.elder {
		t.Errorf("confirmed by %s with %s", by, method)
	}
}

func TestElderConfirmsWithPIN(t *testing.T) {
	dose := newDose(t)
	if code, _ := dose.confirmWithPIN(t, dose.elder, "ELDER", "1234"); code != http.StatusPreconditionFailed {
		t.Errorf("without a PIN set: taken = %d, want 412", code)
	}
	if err := pin.NewService(dose.db).Set(context.Background(), dose.elder, "", "1234"); err != nil {
		t.Fatal(err)
	}
	if code, _ := dose.confirmWithPIN(t, dose.elder, "ELDER", "4321"); code != http.StatusForbidden {
		t.Errorf("wrong PIN: taken = %d, want 403", code)
	}
	otherElder := dbtest.AddUser(t, dose.db, "ELDER", "")
	if code, _ := dose.confirmWithPIN(t, otherElder, "ELDER", "1234"); code != http.StatusForbidden {
		t.Errorf("another elder: taken = %d, want 403", code)
	}
	if status, _, _ := dose.state(t); status != "PENDING" {
		t.Fatalf("status = %s", status)
	}
	if code, grantUsed := dose.confirmWithPIN(t, dose.elder, "ELDER", "1234"); code != http.StatusNoContent || grantUsed {
		t.Fatalf("taken = %d, grant used = %v", code, grantUsed)
	}
	if method, by := dose.confirmation(t); method != "PIN" || by != dose.elder {
		t.Errorf("confirmed by %s with %s", by, method)
	}
}
