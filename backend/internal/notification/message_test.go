package notification

import (
	"testing"
	"time"
)

func TestReminderShowsLocalTime(t *testing.T) {
	t.Setenv("APP_TIMEZONE", "Asia/Ho_Chi_Minh")
	service := NewService(nil, nil)
	scheduled := time.Date(2026, 12, 28, 13, 27, 0, 0, time.UTC)

	message := service.reminderMessage("token", "medicine-1", "Amlodipine", scheduled)

	if want := "Amlodipine — 20:27"; message.Notification.Body != want {
		t.Fatalf("body = %q, want %q", message.Notification.Body, want)
	}
	if want := "2026-12-28T13:27:00Z"; message.Data["scheduled_time"] != want {
		t.Fatalf("scheduled_time = %q, want %q", message.Data["scheduled_time"], want)
	}
	if got := message.Android.Notification.ChannelID; got != "medication_reminders" {
		t.Fatalf("channel = %q", got)
	}
}
