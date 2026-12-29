// Package dbtest gives tests a migrated PostgreSQL schema of their own.
package dbtest

import (
	"context"
	"database/sql"
	"net/url"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"

	"github.com/dearly/backend/pkg/database"
	"github.com/google/uuid"
	_ "github.com/lib/pq"
)

// Open skips the test unless TEST_DATABASE_URL is set. The schema is dropped
// when the test ends.
func Open(t *testing.T) *sql.DB {
	t.Helper()
	dsn := os.Getenv("TEST_DATABASE_URL")
	if dsn == "" {
		t.Skip("TEST_DATABASE_URL is not set")
	}
	admin := open(t, dsn)
	schema := "test_" + strings.ReplaceAll(uuid.NewString(), "-", "")
	if _, err := admin.Exec("CREATE SCHEMA " + schema); err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _, _ = admin.Exec("DROP SCHEMA " + schema + " CASCADE") })

	address, err := url.Parse(dsn)
	if err != nil {
		t.Fatal(err)
	}
	query := address.Query()
	query.Set("search_path", schema)
	address.RawQuery = query.Encode()
	db := open(t, address.String())
	if err := database.Migrate(context.Background(), db, MigrationsDir()); err != nil {
		t.Fatal(err)
	}
	return db
}

// MigrationsDir returns the backend's migrations directory.
func MigrationsDir() string {
	_, file, _, _ := runtime.Caller(0)
	return filepath.Join(filepath.Dir(file), "..", "..", "..", "migrations")
}

// AddUser creates a user, with a push token unless it is empty.
func AddUser(t *testing.T, db *sql.DB, role, token string) string {
	t.Helper()
	var id string
	if err := db.QueryRow(`
		INSERT INTO users(name, role, fcm_token) VALUES('Test', $1, NULLIF($2,''))
		RETURNING id::text`, role, token).Scan(&id); err != nil {
		t.Fatal(err)
	}
	return id
}

// PushToken returns the user's push token, or an empty string.
func PushToken(t *testing.T, db *sql.DB, userID string) string {
	t.Helper()
	var token sql.NullString
	if err := db.QueryRow(`SELECT fcm_token FROM users WHERE id=$1`, userID).Scan(&token); err != nil {
		t.Fatal(err)
	}
	return token.String
}

func open(t *testing.T, dsn string) *sql.DB {
	t.Helper()
	db, err := sql.Open("postgres", dsn)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = db.Close() })
	return db
}
