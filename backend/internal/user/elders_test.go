package user

import (
	"context"
	"testing"
	"time"

	"github.com/dearly/backend/pkg/database/dbtest"
)

func TestListingEldersNeedsOnlyOneConnection(t *testing.T) {
	db := dbtest.Open(t)
	caregiver := dbtest.AddUser(t, db, "CAREGIVER", "")
	elders := []string{dbtest.AddUser(t, db, "ELDER", ""), dbtest.AddUser(t, db, "ELDER", "")}
	for _, elder := range elders {
		if _, err := db.Exec(`INSERT INTO caregiver_elder_links(caregiver_id,elder_id) VALUES($1,$2)`, caregiver, elder); err != nil {
			t.Fatal(err)
		}
	}
	db.SetMaxOpenConns(1)
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	profiles, err := NewService(db).GetEldersForCaregiver(ctx, caregiver)

	if err != nil {
		t.Fatal(err)
	}
	if len(profiles) != 2 || profiles[0].ID != elders[0] || profiles[1].ID != elders[1] {
		t.Errorf("profiles = %+v", profiles)
	}
}
