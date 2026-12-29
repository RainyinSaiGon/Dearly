package pin

import (
	"context"
	"database/sql"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"

	"github.com/dearly/backend/internal/access"
	"github.com/dearly/backend/internal/auth"
	"github.com/dearly/backend/pkg/database/dbtest"
	"github.com/gin-gonic/gin"
	"golang.org/x/crypto/bcrypt"
)

func newElder(t *testing.T) (*Service, *sql.DB, string) {
	t.Helper()
	db := dbtest.Open(t)
	return &Service{db: db, hashCost: bcrypt.MinCost}, db, dbtest.AddUser(t, db, "ELDER", "")
}

func expect(t *testing.T, step string, got, want error) {
	t.Helper()
	if !errors.Is(got, want) {
		t.Fatalf("%s: error = %v, want %v", step, got, want)
	}
}

func TestPINIsHashedAndChangedOnlyWithTheCurrentOne(t *testing.T) {
	service, db, elder := newElder(t)
	ctx := context.Background()
	expect(t, "verify before set", service.Verify(ctx, elder, "1234"), ErrNotSet)
	for _, bad := range []string{"", "123", "12345", "12a4", "１２３４", "1234\n"} {
		expect(t, "set "+bad, service.Set(ctx, elder, "", bad), ErrInvalidFormat)
	}
	expect(t, "first set", service.Set(ctx, elder, "", "1234"), nil)
	var stored string
	if err := db.QueryRow(`SELECT pin_hash FROM elder_pins WHERE user_id=$1`, elder).Scan(&stored); err != nil ||
		strings.Contains(stored, "1234") {
		t.Fatalf("stored %q, error %v", stored, err)
	}
	expect(t, "change without current", service.Set(ctx, elder, "", "9999"), ErrWrong)
	expect(t, "old PIN still valid", service.Verify(ctx, elder, "1234"), nil)
	expect(t, "change", service.Set(ctx, elder, "1234", "5678"), nil)
	expect(t, "old PIN", service.Verify(ctx, elder, "1234"), ErrWrong)
	expect(t, "new PIN", service.Verify(ctx, elder, "5678"), nil)
}

func TestWrongPINsLockForAWhile(t *testing.T) {
	service, db, elder := newElder(t)
	ctx := context.Background()
	expect(t, "set", service.Set(ctx, elder, "", "1234"), nil)

	// A right PIN starts the count again.
	for i := 0; i < maxFailedAttempts-1; i++ {
		expect(t, "wrong", service.Verify(ctx, elder, "0000"), ErrWrong)
	}
	expect(t, "right", service.Verify(ctx, elder, "1234"), nil)

	// Parallel tries, by either route, do not get past the limit.
	results := make(chan error, 20)
	var group sync.WaitGroup
	for i := 0; i < cap(results); i++ {
		group.Add(1)
		go func() {
			defer group.Done()
			if i%2 == 0 {
				results <- service.Verify(ctx, elder, "0000")
			} else {
				results <- service.Set(ctx, elder, "0000", "9999")
			}
		}()
	}
	group.Wait()
	close(results)
	wrong := 0
	for err := range results {
		if errors.Is(err, ErrWrong) {
			wrong++
		} else if !errors.Is(err, ErrLocked) {
			t.Errorf("unexpected result %v", err)
		}
	}
	if wrong != maxFailedAttempts-1 {
		t.Errorf("%d wrong tries before the lock, want %d", wrong, maxFailedAttempts-1)
	}
	expect(t, "right while locked", service.Verify(ctx, elder, "1234"), ErrLocked)
	if _, err := db.Exec(`UPDATE elder_pins SET locked_until=NOW()-INTERVAL '1 second'`); err != nil {
		t.Fatal(err)
	}
	expect(t, "wrong after the lock", service.Verify(ctx, elder, "0000"), ErrWrong)
	expect(t, "right after the lock", service.Verify(ctx, elder, "1234"), nil)
}

func TestWhoCanUseThePINRoutes(t *testing.T) {
	service, db, elder := newElder(t)
	caregiver := dbtest.AddUser(t, db, "CAREGIVER", "")
	stranger := dbtest.AddUser(t, db, "CAREGIVER", "")
	if _, err := db.Exec(`INSERT INTO caregiver_elder_links(caregiver_id,elder_id) VALUES($1,$2)`,
		caregiver, elder); err != nil {
		t.Fatal(err)
	}
	gin.SetMode(gin.TestMode)
	call := func(userID, role, method, path, body string) *httptest.ResponseRecorder {
		router := gin.New()
		router.Use(func(c *gin.Context) {
			c.Set(auth.ContextUserID, userID)
			c.Set(auth.ContextRole, role)
		})
		NewHandler(service, access.Resolver{DB: db}).RegisterRoutes(router.Group("/users"))
		recorder := httptest.NewRecorder()
		router.ServeHTTP(recorder, httptest.NewRequest(method, "/users"+path, strings.NewReader(body)))
		return recorder
	}
	remove := "/me/elders/" + elder + "/pin"
	for _, step := range []struct {
		name, user, role, method, path, body string
		code                                 int
		answer                               string
	}{
		{"not set yet", elder, "ELDER", "GET", "/me/pin", "", http.StatusOK, `"is_set":false`},
		{"caregiver sets own", caregiver, "CAREGIVER", "PUT", "/me/pin", `{"pin":"1234"}`, http.StatusForbidden, "role"},
		{"bad format", elder, "ELDER", "PUT", "/me/pin", `{"pin":"12"}`, http.StatusBadRequest, "pin_invalid"},
		{"set", elder, "ELDER", "PUT", "/me/pin", `{"pin":"1234"}`, http.StatusNoContent, ""},
		{"change without current", elder, "ELDER", "PUT", "/me/pin", `{"pin":"5678"}`, http.StatusForbidden, "pin_wrong"},
		{"elder removes", elder, "ELDER", "DELETE", remove, "", http.StatusForbidden, "role"},
		{"stranger removes", stranger, "CAREGIVER", "DELETE", remove, "", http.StatusForbidden, "elder_access"},
		{"still set", elder, "ELDER", "GET", "/me/pin", "", http.StatusOK, `"is_set":true`},
		{"caregiver removes", caregiver, "CAREGIVER", "DELETE", remove, "", http.StatusNoContent, ""},
		{"set again", elder, "ELDER", "PUT", "/me/pin", `{"pin":"5678"}`, http.StatusNoContent, ""},
	} {
		got := call(step.user, step.role, step.method, step.path, step.body)
		if got.Code != step.code || !strings.Contains(got.Body.String(), step.answer) {
			t.Errorf("%s: %d %s, want %d %s", step.name, got.Code, got.Body, step.code, step.answer)
		}
	}
}
