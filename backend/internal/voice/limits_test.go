package voice

import (
	"bytes"
	"io"
	"mime/multipart"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/alicebob/miniredis/v2"
	"github.com/dearly/backend/pkg/events"
	"github.com/dearly/backend/pkg/ratelimit"
	"github.com/gin-gonic/gin"
	"github.com/redis/go-redis/v9"
)

// newVoiceAPI serves the real routes in front of a fake voice service and
// counts the requests that reach it.
func newVoiceAPI(t *testing.T, dailyLimit int) (http.Handler, *atomic.Int32) {
	t.Helper()
	gin.SetMode(gin.TestMode)
	var aiRequests atomic.Int32
	ai := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		aiRequests.Add(1)
		_, _ = io.WriteString(w, `{"intent":"GREETING","transcript":"xin chào"}`)
	}))
	t.Cleanup(ai.Close)
	client := redis.NewClient(&redis.Options{Addr: miniredis.RunT(t).Addr()})
	t.Cleanup(func() { _ = client.Close() })
	limiter := ratelimit.New(client)

	router := gin.New()
	handler := NewHandler(NewService(nil, ai.URL, events.NoopPublisher{}))
	handler.RegisterPublicRoutes(router.Group("/public"), limiter.Middleware(PublicLimits(dailyLimit)...))
	handler.RegisterRoutes(router.Group("/voice"), limiter.Middleware(UserLimits()...))
	return router, &aiRequests
}

func audioForm(t *testing.T, size int) (*bytes.Buffer, string) {
	t.Helper()
	body := &bytes.Buffer{}
	form := multipart.NewWriter(body)
	_ = form.WriteField("phrase_index", "0")
	part, err := form.CreateFormFile("audio", "voice.m4a")
	if err != nil {
		t.Fatal(err)
	}
	_, _ = part.Write(make([]byte, size))
	_ = form.Close()
	return body, form.FormDataContentType()
}

func post(api http.Handler, path, contentType string, body io.Reader) *httptest.ResponseRecorder {
	request := httptest.NewRequest(http.MethodPost, path, body)
	request.Header.Set("Content-Type", contentType)
	response := httptest.NewRecorder()
	api.ServeHTTP(response, request)
	return response
}

func TestPublicQueryStopsAtRateLimit(t *testing.T) {
	api, aiRequests := newVoiceAPI(t, 2000)
	for i := 1; i <= 12; i++ {
		body, contentType := audioForm(t, minAudioBytes)
		want := http.StatusOK
		if i > 10 {
			want = http.StatusTooManyRequests
		}
		if got := post(api, "/public/query", contentType, body).Code; got != want {
			t.Fatalf("request %d: status = %d, want %d", i, got, want)
		}
	}
	if got := aiRequests.Load(); got != 10 {
		t.Fatalf("voice service got %d requests, want 10", got)
	}
}

func TestPublicQueryStopsAtDailyLimit(t *testing.T) {
	api, aiRequests := newVoiceAPI(t, 0)
	body, contentType := audioForm(t, minAudioBytes)
	if got := post(api, "/public/query", contentType, body).Code; got != http.StatusTooManyRequests {
		t.Fatalf("status = %d, want 429", got)
	}
	if got := aiRequests.Load(); got != 0 {
		t.Fatalf("voice service got %d requests, want 0", got)
	}
}

func TestVoiceUploadSizeLimits(t *testing.T) {
	api, aiRequests := newVoiceAPI(t, 2000)
	for _, path := range []string{"/public/query", "/voice/query", "/voice/enroll", "/voice/verify"} {
		for _, size := range []int{maxAudioBytes + 1, maxRequestBytes + 1} {
			for _, sized := range []bool{true, false} {
				body, contentType := audioForm(t, size)
				var reader io.Reader = body
				if !sized {
					reader = struct{ io.Reader }{body} // sent without Content-Length
				}
				if got := post(api, path, contentType, reader).Code; got != http.StatusRequestEntityTooLarge {
					t.Fatalf("%s, %d bytes, sized %v: status = %d, want 413", path, size, sized, got)
				}
			}
		}
	}
	if got := aiRequests.Load(); got != 0 {
		t.Fatalf("voice service got %d requests, want 0", got)
	}
	body, contentType := audioForm(t, maxAudioBytes)
	if got := post(api, "/public/query", contentType, body).Code; got != http.StatusOK {
		t.Fatalf("largest allowed audio: status = %d, want 200", got)
	}
}

func TestOversizedUploadIsNotReadInFull(t *testing.T) {
	api, _ := newVoiceAPI(t, 2000)
	form, contentType := audioForm(t, 50<<20)
	total := form.Len()
	if got := post(api, "/public/query", contentType, struct{ io.Reader }{form}).Code; got != http.StatusRequestEntityTooLarge {
		t.Fatalf("status = %d, want 413", got)
	}
	if read := total - form.Len(); read > maxRequestBytes+64<<10 {
		t.Fatalf("read %d of %d bytes", read, total)
	}
}

func TestVoiceUploadWithoutForm(t *testing.T) {
	api, _ := newVoiceAPI(t, 2000)
	if got := post(api, "/public/query", "text/plain", strings.NewReader("hello")).Code; got != http.StatusBadRequest {
		t.Fatalf("status = %d, want 400", got)
	}
}
