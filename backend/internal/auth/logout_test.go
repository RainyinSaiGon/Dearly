package auth

import (
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/dearly/backend/pkg/database/dbtest"
	"github.com/dearly/backend/pkg/events"
	jwtpkg "github.com/dearly/backend/pkg/jwt"
	"github.com/gin-gonic/gin"
	"github.com/redis/go-redis/v9"
)

func TestLogoutReleasesPushToken(t *testing.T) {
	db := dbtest.Open(t)
	t.Setenv("JWT_SECRET", "test-secret-test-secret-test-secret")
	jwtService, err := jwtpkg.NewService()
	if err != nil {
		t.Fatal(err)
	}
	// Nothing listens here: the push token must go even if Redis is down.
	redisClient := redis.NewClient(&redis.Options{Addr: "127.0.0.1:1", MaxRetries: -1})
	defer redisClient.Close()
	gin.SetMode(gin.TestMode)
	router := gin.New()
	NewHandler(NewService(db, redisClient, nil, jwtService, events.NoopPublisher{})).RegisterRoutes(router.Group("/auth"))

	for _, test := range []struct{ name, sent, want string }{
		{"this phone", `,"fcm_token":"phone"`, ""},
		{"user moved to another phone", `,"fcm_token":"old-phone"`, "phone"},
		{"older app without the token", "", ""},
	} {
		t.Run(test.name, func(t *testing.T) {
			userID := dbtest.AddUser(t, db, "ELDER", "phone")
			defer db.Exec(`DELETE FROM users WHERE id=$1`, userID)
			refresh, err := jwtService.GenerateRefreshToken(userID, "ELDER")
			if err != nil {
				t.Fatal(err)
			}
			body := `{"refresh_token":"` + refresh + `"` + test.sent + `}`
			router.ServeHTTP(httptest.NewRecorder(), httptest.NewRequest(http.MethodPost, "/auth/logout", strings.NewReader(body)))
			if got := dbtest.PushToken(t, db, userID); got != test.want {
				t.Errorf("token = %q, want %q", got, test.want)
			}
		})
	}
}
