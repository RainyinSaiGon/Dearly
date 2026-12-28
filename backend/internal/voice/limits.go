package voice

import (
	"errors"
	"net/http"
	"time"

	"github.com/dearly/backend/internal/auth"
	"github.com/dearly/backend/pkg/ratelimit"
	"github.com/gin-gonic/gin"
)

const (
	// The app records at most 30 seconds at 96 kbps, which is about 360 KB.
	maxAudioBytes = 2 << 20
	// maxRequestBytes leaves room for form fields and multipart headers.
	maxRequestBytes = maxAudioBytes + 64<<10
)

// PublicLimits caps the signed-out assistant, whose requests cost compute and
// OpenAI usage but cannot be tied to an account.
func PublicLimits(dailyLimit int) []ratelimit.Rule {
	return []ratelimit.Rule{
		{Name: "voice-public-minute", Limit: 10, Window: time.Minute, Key: ratelimit.ByClientIP},
		{Name: "voice-public-day", Limit: 200, Window: 24 * time.Hour, Key: ratelimit.ByClientIP},
		{Name: "voice-public-total", Limit: dailyLimit, Window: 24 * time.Hour, Key: ratelimit.Global},
	}
}

// UserLimits is generous enough not to affect normal use. A Redis outage must
// not stop an elder from confirming a dose, so these rules then let requests in.
func UserLimits() []ratelimit.Rule {
	return []ratelimit.Rule{
		{Name: "voice-user-minute", Limit: 30, Window: time.Minute, Key: auth.UserID, AllowOnError: true},
		{Name: "voice-user-day", Limit: 1000, Window: 24 * time.Hour, Key: auth.UserID, AllowOnError: true},
	}
}

// limitUpload parses the form here, because gin hides the size error when a
// handler reads a form field first.
func limitUpload(c *gin.Context) {
	if c.Request.ContentLength > maxRequestBytes {
		rejectLargeAudio(c)
		return
	}
	c.Request.Body = http.MaxBytesReader(c.Writer, c.Request.Body, maxRequestBytes)
	if err := c.Request.ParseMultipartForm(maxRequestBytes); err != nil {
		var tooLarge *http.MaxBytesError
		if errors.As(err, &tooLarge) {
			rejectLargeAudio(c)
			return
		}
		c.AbortWithStatusJSON(http.StatusBadRequest, gin.H{"error": "audio_required"})
		return
	}
	c.Next()
}

func rejectLargeAudio(c *gin.Context) {
	c.AbortWithStatusJSON(http.StatusRequestEntityTooLarge, gin.H{"error": "audio_too_large"})
}
