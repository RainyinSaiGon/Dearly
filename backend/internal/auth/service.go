package auth

import (
	"context"
	"crypto/sha256"
	"database/sql"
	"encoding/hex"
	"errors"
	"fmt"
	"strings"

	firebaseauth "firebase.google.com/go/v4/auth"
	"github.com/dearly/backend/pkg/events"
	jwtpkg "github.com/dearly/backend/pkg/jwt"
	"github.com/dearly/backend/pkg/pushtoken"
	"github.com/redis/go-redis/v9"
)

var (
	ErrInvalidRole           = errors.New("role must be ELDER or CAREGIVER")
	ErrInvalidToken          = errors.New("invalid authentication token")
	ErrRoleSelectionRequired = errors.New("a new account must select a role")
)

type FirebaseTokenVerifier interface {
	VerifyIDToken(ctx context.Context, idToken string) (*firebaseauth.Token, error)
}

type User struct {
	ID          string  `json:"id"`
	PhoneNumber *string `json:"phone_number,omitempty"`
	Email       *string `json:"email,omitempty"`
	Name        string  `json:"name"`
	Role        string  `json:"role"`
	AvatarURL   *string `json:"avatar_url,omitempty"`
}

type Session struct {
	AccessToken  string `json:"access_token"`
	RefreshToken string `json:"refresh_token"`
	ExpiresIn    int64  `json:"expires_in"`
	User         User   `json:"user"`
}

type Service struct {
	db       *sql.DB
	redis    *redis.Client
	firebase FirebaseTokenVerifier
	jwt      *jwtpkg.Service
	events   events.Publisher
}

const upsertUserQuery = `
	INSERT INTO users(firebase_uid, phone_number, email, name, role, avatar_url)
	VALUES($1, NULLIF($2,''), NULLIF($3,''), $4, $5, NULLIF($6,''))
	ON CONFLICT(firebase_uid) WHERE firebase_uid IS NOT NULL DO UPDATE SET
		phone_number=COALESCE(EXCLUDED.phone_number, users.phone_number),
		email=COALESCE(EXCLUDED.email, users.email),
		name=CASE WHEN users.name IN ('', 'Dearly user') THEN EXCLUDED.name ELSE users.name END,
		avatar_url=COALESCE(EXCLUDED.avatar_url, users.avatar_url),
		updated_at=NOW()
	RETURNING id::text, phone_number, email, name, role, avatar_url`

func NewService(db *sql.DB, redisClient *redis.Client, firebase FirebaseTokenVerifier, jwtService *jwtpkg.Service, publisher events.Publisher) *Service {
	return &Service{db: db, redis: redisClient, firebase: firebase, jwt: jwtService, events: publisher}
}

func (s *Service) CreateSession(ctx context.Context, firebaseIDToken, requestedRole string) (*Session, error) {
	token, err := s.firebase.VerifyIDToken(ctx, firebaseIDToken)
	if err != nil {
		return nil, fmt.Errorf("%w: %v", ErrInvalidToken, err)
	}

	identity := identityFromClaims(token.Claims)
	phone, email, name, avatar := identity.phone, identity.email, identity.name, identity.avatar
	if user, err := s.findExistingUser(ctx, token.UID, phone, email); err == nil {
		session, err := s.issueSession(ctx, user)
		if err != nil {
			return nil, err
		}
		_ = s.events.Publish(ctx, "auth.session.created", user.ID, map[string]any{"user_id": user.ID, "role": user.Role})
		return session, nil
	} else if !errors.Is(err, sql.ErrNoRows) {
		return nil, err
	}

	role := strings.ToUpper(strings.TrimSpace(requestedRole))
	if role == "" {
		return nil, ErrRoleSelectionRequired
	}
	if role != "ELDER" && role != "CAREGIVER" {
		return nil, ErrInvalidRole
	}

	user, err := s.upsertUser(ctx, token.UID, phone, email, name, role, avatar)
	if err != nil {
		return nil, err
	}
	if role == "ELDER" {
		if _, err := s.db.ExecContext(ctx, `INSERT INTO elder_profiles(user_id) VALUES($1) ON CONFLICT(user_id) DO NOTHING`, user.ID); err != nil {
			return nil, fmt.Errorf("create elder profile: %w", err)
		}
	}

	session, err := s.issueSession(ctx, user)
	if err != nil {
		return nil, err
	}
	_ = s.events.Publish(ctx, "auth.session.created", user.ID, map[string]any{"user_id": user.ID, "role": user.Role})
	return session, nil
}

// findExistingUser makes a role-less sign-in safe: only the same Firebase
// identity, or an older unclaimed profile with the same verified phone/email,
// may resume an account. A different Firebase identity cannot claim it.
func (s *Service) findExistingUser(ctx context.Context, uid, phone, email string) (User, error) {
	var user User
	err := s.db.QueryRowContext(ctx, `
		SELECT id::text, phone_number, email, name, role, avatar_url
		FROM users
		WHERE firebase_uid=$1 OR (
			firebase_uid IS NULL AND (
				(NULLIF($2,'') IS NOT NULL AND phone_number=NULLIF($2,'')) OR
				(NULLIF($3,'') IS NOT NULL AND email=NULLIF($3,''))
			)
		)
		ORDER BY CASE WHEN firebase_uid=$1 THEN 0 ELSE 1 END
		LIMIT 1`, uid, phone, email,
	).Scan(&user.ID, &user.PhoneNumber, &user.Email, &user.Name, &user.Role, &user.AvatarURL)
	if err != nil {
		return User{}, err
	}
	if _, err := s.db.ExecContext(ctx,
		`UPDATE users SET firebase_uid=$1, updated_at=NOW() WHERE id=$2 AND firebase_uid IS NULL`,
		uid, user.ID,
	); err != nil {
		return User{}, fmt.Errorf("claim existing Firebase user: %w", err)
	}
	return user, nil
}

func (s *Service) Refresh(ctx context.Context, refreshToken string) (*Session, error) {
	claims, err := s.jwt.ValidateToken(refreshToken)
	if err != nil || claims.TokenType != "refresh" {
		return nil, ErrInvalidToken
	}
	storedHash, err := s.redis.Get(ctx, refreshKey(claims.ID)).Result()
	if errors.Is(err, redis.Nil) {
		return nil, ErrInvalidToken
	}
	if err != nil {
		return nil, fmt.Errorf("read refresh token: %w", err)
	}
	if storedHash != tokenHash(refreshToken) {
		return nil, ErrInvalidToken
	}

	user, err := s.getUser(ctx, claims.UserID)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, ErrInvalidToken
	}
	if err != nil {
		return nil, err
	}
	_ = s.redis.Del(ctx, refreshKey(claims.ID)).Err()
	return s.issueSession(ctx, user)
}

// Logout ends the session and stops push notifications to the phone.
func (s *Service) Logout(ctx context.Context, refreshToken, pushToken string) error {
	claims, err := s.jwt.ValidateToken(refreshToken)
	if err != nil || claims.TokenType != "refresh" {
		return ErrInvalidToken
	}
	return errors.Join(
		pushtoken.Release(ctx, s.db, claims.UserID, pushToken),
		s.redis.Del(ctx, refreshKey(claims.ID)).Err(),
	)
}

func (s *Service) issueSession(ctx context.Context, user User) (*Session, error) {
	access, err := s.jwt.GenerateAccessToken(user.ID, user.Role)
	if err != nil {
		return nil, err
	}
	refresh, err := s.jwt.GenerateRefreshToken(user.ID, user.Role)
	if err != nil {
		return nil, err
	}
	claims, err := s.jwt.ValidateToken(refresh)
	if err != nil {
		return nil, err
	}
	if err := s.redis.Set(ctx, refreshKey(claims.ID), tokenHash(refresh), s.jwt.RefreshExpiry()).Err(); err != nil {
		return nil, fmt.Errorf("store refresh token: %w", err)
	}
	return &Session{
		AccessToken: access, RefreshToken: refresh,
		ExpiresIn: int64(s.jwt.AccessExpiry().Seconds()), User: user,
	}, nil
}

func (s *Service) upsertUser(ctx context.Context, uid, phone, email, name, role, avatar string) (User, error) {
	var user User
	if _, err := s.db.ExecContext(ctx, `
		UPDATE users SET firebase_uid=$1, updated_at=NOW()
		WHERE firebase_uid IS NULL AND (
			(NULLIF($2,'') IS NOT NULL AND phone_number=NULLIF($2,'')) OR
			(NULLIF($3,'') IS NOT NULL AND email=NULLIF($3,''))
		)`, uid, phone, email); err != nil {
		return User{}, fmt.Errorf("link existing Firebase user: %w", err)
	}
	err := s.db.QueryRowContext(ctx, upsertUserQuery,
		uid, phone, email, name, role, avatar,
	).Scan(&user.ID, &user.PhoneNumber, &user.Email, &user.Name, &user.Role, &user.AvatarURL)
	if err != nil {
		return User{}, fmt.Errorf("upsert user: %w", err)
	}
	return user, nil
}

func (s *Service) getUser(ctx context.Context, userID string) (User, error) {
	var user User
	err := s.db.QueryRowContext(ctx, `
		SELECT id::text, phone_number, email, name, role, avatar_url
		FROM users WHERE id=$1`, userID,
	).Scan(&user.ID, &user.PhoneNumber, &user.Email, &user.Name, &user.Role, &user.AvatarURL)
	if err != nil {
		return User{}, fmt.Errorf("get user: %w", err)
	}
	return user, nil
}

type firebaseIdentity struct {
	phone, email, name, avatar string
}

// identityFromClaims reads the profile from a validated Firebase token. An
// email the user has not proven they own is dropped, because emails are used to
// link accounts and are unique. Firebase only issues verified phone numbers.
func identityFromClaims(claims map[string]interface{}) firebaseIdentity {
	identity := firebaseIdentity{
		phone:  claimString(claims, "phone_number"),
		name:   claimString(claims, "name"),
		avatar: claimString(claims, "picture"),
	}
	if verified, _ := claims["email_verified"].(bool); verified {
		identity.email = claimString(claims, "email")
	}
	if identity.name == "" {
		switch {
		case identity.phone != "":
			identity.name = identity.phone
		case identity.email != "":
			identity.name = strings.Split(identity.email, "@")[0]
		default:
			identity.name = "Dearly user"
		}
	}
	return identity
}

func claimString(claims map[string]interface{}, name string) string {
	value, _ := claims[name].(string)
	return value
}

func tokenHash(token string) string {
	sum := sha256.Sum256([]byte(token))
	return hex.EncodeToString(sum[:])
}

func refreshKey(jti string) string {
	return "refresh:" + jti
}
