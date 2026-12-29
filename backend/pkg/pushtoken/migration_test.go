package pushtoken

import (
	"os"
	"path/filepath"
	"testing"

	"github.com/dearly/backend/pkg/database/dbtest"
)

func TestMigrationKeepsNewestOwnerOfSharedToken(t *testing.T) {
	db := dbtest.Open(t)
	if _, err := db.Exec(`DROP INDEX idx_users_fcm_token`); err != nil {
		t.Fatal(err)
	}
	older := dbtest.AddUser(t, db, "ELDER", "shared")
	newer := dbtest.AddUser(t, db, "ELDER", "shared")
	other := dbtest.AddUser(t, db, "ELDER", "own")
	if _, err := db.Exec(`UPDATE users SET updated_at=NOW()-INTERVAL '1 day' WHERE id=$1`, older); err != nil {
		t.Fatal(err)
	}

	migration, err := os.ReadFile(filepath.Join(dbtest.MigrationsDir(), "014_unique_push_tokens.sql"))
	if err != nil {
		t.Fatal(err)
	}
	if _, err := db.Exec(string(migration)); err != nil {
		t.Fatal(err)
	}

	for id, want := range map[string]string{older: "", newer: "shared", other: "own"} {
		if got := dbtest.PushToken(t, db, id); got != want {
			t.Errorf("token = %q, want %q", got, want)
		}
	}
}
