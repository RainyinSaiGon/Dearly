package auth

import (
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/alicebob/miniredis/v2"
	"github.com/dearly/backend/pkg/events"
	jwtpkg "github.com/dearly/backend/pkg/jwt"
	"github.com/gin-gonic/gin"
	"github.com/redis/go-redis/v9"
)

// The app signs the user out on 401, so only a dead session may return it.
func TestRefreshTellsDeadSessionFromOutage(t *testing.T) {
	t.Setenv("JWT_SECRET", "test-secret-test-secret-test-secret")
	jwtService, err := jwtpkg.NewService()
	if err != nil {
		t.Fatal(err)
	}
	refresh, err := jwtService.GenerateRefreshToken("user", "ELDER")
	if err != nil {
		t.Fatal(err)
	}
	gin.SetMode(gin.TestMode)

	for _, test := range []struct {
		name string
		down bool
		want int
	}{
		{"session no longer stored", false, http.StatusUnauthorized},
		{"redis down", true, http.StatusServiceUnavailable},
	} {
		t.Run(test.name, func(t *testing.T) {
			server := miniredis.RunT(t)
			client := redis.NewClient(&redis.Options{Addr: server.Addr(), MaxRetries: -1})
			defer client.Close()
			if test.down {
				server.Close()
			}
			router := gin.New()
			NewHandler(NewService(nil, client, nil, jwtService, events.NoopPublisher{})).RegisterRoutes(router.Group("/auth"))
			response := httptest.NewRecorder()
			body := strings.NewReader(`{"refresh_token":"` + refresh + `"}`)
			router.ServeHTTP(response, httptest.NewRequest(http.MethodPost, "/auth/refresh", body))
			if response.Code != test.want {
				t.Errorf("status = %d, want %d", response.Code, test.want)
			}
		})
	}
}
