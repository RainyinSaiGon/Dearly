package ratelimit

import (
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"github.com/alicebob/miniredis/v2"
	"github.com/gin-gonic/gin"
	"github.com/redis/go-redis/v9"
)

func newRouter(t *testing.T, rules ...Rule) (*miniredis.Miniredis, func(remoteAddr, forwardedFor string) *httptest.ResponseRecorder) {
	t.Helper()
	gin.SetMode(gin.TestMode)
	server := miniredis.RunT(t)
	client := redis.NewClient(&redis.Options{Addr: server.Addr(), MaxRetries: -1})
	t.Cleanup(func() { _ = client.Close() })
	router := gin.New()
	if err := router.SetTrustedProxies(nil); err != nil {
		t.Fatal(err)
	}
	router.GET("/", New(client).Middleware(rules...), func(c *gin.Context) { c.Status(http.StatusOK) })
	return server, func(remoteAddr, forwardedFor string) *httptest.ResponseRecorder {
		request := httptest.NewRequest(http.MethodGet, "/", nil)
		request.RemoteAddr = remoteAddr
		if forwardedFor != "" {
			request.Header.Set("X-Forwarded-For", forwardedFor)
		}
		response := httptest.NewRecorder()
		router.ServeHTTP(response, request)
		return response
	}
}

func expectStatus(t *testing.T, response *httptest.ResponseRecorder, want int) {
	t.Helper()
	if response.Code != want {
		t.Fatalf("status = %d, want %d", response.Code, want)
	}
}

func TestMiddlewareLimitsEachClientUntilWindowEnds(t *testing.T) {
	server, get := newRouter(t, Rule{Name: "ip", Limit: 2, Window: time.Minute, Key: ByClientIP})
	expectStatus(t, get("1.1.1.1:1", ""), http.StatusOK)
	expectStatus(t, get("1.1.1.1:2", ""), http.StatusOK)
	rejected := get("1.1.1.1:3", "9.9.9.9")
	expectStatus(t, rejected, http.StatusTooManyRequests)
	if got := rejected.Header().Get("Retry-After"); got != "60" {
		t.Fatalf("Retry-After = %q, want 60", got)
	}
	expectStatus(t, get("2.2.2.2:1", ""), http.StatusOK)

	server.FastForward(time.Minute)
	expectStatus(t, get("1.1.1.1:4", ""), http.StatusOK)
}

func TestMiddlewareRejectedClientDoesNotUseGlobalLimit(t *testing.T) {
	_, get := newRouter(t,
		Rule{Name: "ip", Limit: 1, Window: time.Minute, Key: ByClientIP},
		Rule{Name: "all", Limit: 2, Window: time.Hour, Key: Global},
	)
	expectStatus(t, get("1.1.1.1:1", ""), http.StatusOK)
	expectStatus(t, get("1.1.1.1:1", ""), http.StatusTooManyRequests)
	expectStatus(t, get("2.2.2.2:1", ""), http.StatusOK)
	expectStatus(t, get("3.3.3.3:1", ""), http.StatusTooManyRequests)
}

func TestMiddlewareGroupsIPv6ClientsByNetwork(t *testing.T) {
	_, get := newRouter(t, Rule{Name: "ip", Limit: 1, Window: time.Minute, Key: ByClientIP})
	expectStatus(t, get("[2001:db8:1:1::1]:1", ""), http.StatusOK)
	expectStatus(t, get("[2001:db8:1:1::2]:1", ""), http.StatusTooManyRequests)
	expectStatus(t, get("[2001:db8:1:2::1]:1", ""), http.StatusOK)
}

func TestMiddlewareWhenRedisIsUnavailable(t *testing.T) {
	for allow, want := range map[bool]int{true: http.StatusOK, false: http.StatusServiceUnavailable} {
		server, get := newRouter(t, Rule{Name: "ip", Limit: 1, Window: time.Minute, Key: ByClientIP, AllowOnError: allow})
		server.Close()
		expectStatus(t, get("1.1.1.1:1", ""), want)
	}
}
