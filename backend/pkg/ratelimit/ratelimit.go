// Package ratelimit counts requests in Redis, so limits hold across restarts
// and API instances.
package ratelimit

import (
	"context"
	"fmt"
	"log"
	"math"
	"net/http"
	"net/netip"
	"strconv"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/redis/go-redis/v9"
)

// countRequest starts the window on its first request, so the counter always
// expires, and returns the time left in the window.
var countRequest = redis.NewScript(`
local count = redis.call('INCR', KEYS[1])
if count == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
return {count, redis.call('PTTL', KEYS[1])}`)

// Rule allows Limit requests per Window for each key. Rules are applied in
// order, and a rejected request does not count towards the rules after it.
type Rule struct {
	Name   string
	Limit  int
	Window time.Duration
	Key    func(*gin.Context) string
	// AllowOnError lets requests through when Redis is unavailable.
	AllowOnError bool
}

type Limiter struct{ redis *redis.Client }

func New(client *redis.Client) *Limiter { return &Limiter{redis: client} }

// Middleware rejects a request with 429 before its body is read.
func (l *Limiter) Middleware(rules ...Rule) gin.HandlerFunc {
	return func(c *gin.Context) {
		for _, rule := range rules {
			allowed, retryAfter, err := l.allow(c.Request.Context(), rule, rule.Key(c))
			if err != nil {
				log.Printf("rate limit %s: %v", rule.Name, err)
				if rule.AllowOnError {
					continue
				}
				c.AbortWithStatusJSON(http.StatusServiceUnavailable, gin.H{"error": "service_unavailable"})
				return
			}
			if !allowed {
				c.Header("Retry-After", strconv.Itoa(int(math.Ceil(retryAfter.Seconds()))))
				c.AbortWithStatusJSON(http.StatusTooManyRequests, gin.H{"error": "rate_limited"})
				return
			}
		}
		c.Next()
	}
}

func (l *Limiter) allow(ctx context.Context, rule Rule, key string) (bool, time.Duration, error) {
	result, err := countRequest.Run(ctx, l.redis,
		[]string{fmt.Sprintf("ratelimit:%s:%s", rule.Name, key)}, rule.Window.Milliseconds()).Int64Slice()
	if err != nil {
		return false, 0, err
	}
	return result[0] <= int64(rule.Limit), time.Duration(result[1]) * time.Millisecond, nil
}

// ByClientIP groups IPv6 clients by /64, because one client usually controls
// that whole range.
func ByClientIP(c *gin.Context) string {
	address, err := netip.ParseAddr(c.ClientIP())
	if err != nil {
		return "unknown"
	}
	address = address.Unmap()
	if address.Is6() {
		return netip.PrefixFrom(address.WithZone(""), 64).Masked().String()
	}
	return address.String()
}

// Global shares one counter between all clients.
func Global(*gin.Context) string { return "all" }
