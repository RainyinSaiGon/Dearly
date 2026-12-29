package user

import (
	"context"
	"testing"

	"github.com/dearly/backend/pkg/database/dbtest"
)

func TestProfileUpdateTakesPushTokenFromPreviousUser(t *testing.T) {
	db := dbtest.Open(t)
	previous := dbtest.AddUser(t, db, "ELDER", "phone")
	current := dbtest.AddUser(t, db, "ELDER", "")
	service := NewService(db)
	token, city := "phone", "Huế"

	if _, err := service.Update(context.Background(), current, Updates{FCMToken: &token}); err != nil {
		t.Fatal(err)
	}
	if _, err := service.Update(context.Background(), current, Updates{City: &city}); err != nil {
		t.Fatal(err)
	}

	if got := dbtest.PushToken(t, db, previous); got != "" {
		t.Errorf("previous user still has %q", got)
	}
	if got := dbtest.PushToken(t, db, current); got != "phone" {
		t.Errorf("current user has %q", got)
	}
}
