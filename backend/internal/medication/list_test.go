package medication

import (
	"context"
	"reflect"
	"sync"
	"testing"
	"time"

	"github.com/dearly/backend/pkg/database/dbtest"
	"github.com/dearly/backend/pkg/events"
)

func newListService(t *testing.T) (service *Service, elder string) {
	t.Helper()
	db := dbtest.Open(t)
	db.SetMaxOpenConns(25) // As in database.Connect.
	service = NewService(db, events.NoopPublisher{})
	elder = dbtest.AddUser(t, db, "ELDER", "")
	other := dbtest.AddUser(t, db, "ELDER", "")
	add := func(owner, name string, slots ...string) {
		t.Helper()
		if _, err := service.Create(context.Background(), owner, Input{
			Name: name, FrequencyPerDay: len(slots), TimeSlots: slots,
		}); err != nil {
			t.Fatal(err)
		}
	}
	add(elder, "Metformin", "20:00", "08:00")
	add(elder, "Amlodipine", "09:30")
	add(other, "Aspirin", "09:30")
	return service, elder
}

func TestListReturnsEachMedicationWithItsOwnDoses(t *testing.T) {
	service, elder := newListService(t)
	ctx := context.Background()
	before, err := service.List(ctx, elder)
	if err != nil {
		t.Fatal(err)
	}
	if err := service.MarkTaken(ctx, before[0].ID, elder, before[0].TodayLogs[0].ScheduledTime,
		Confirmation{UserID: elder, Method: ConfirmedByVoice}); err != nil {
		t.Fatal(err)
	}

	medications, err := service.List(ctx, elder)
	if err != nil {
		t.Fatal(err)
	}

	var got []string
	for _, medication := range medications {
		for _, log := range medication.TodayLogs {
			at, err := time.Parse(time.RFC3339, log.ScheduledTime)
			if err != nil {
				t.Fatal(err)
			}
			if log.MedicationID != medication.ID || (log.TakenAt != nil) != (log.Status == "TAKEN") {
				t.Errorf("inconsistent dose %+v", log)
			}
			got = append(got, log.MedicationName+" "+at.In(service.location).Format("15:04")+" "+log.Status)
		}
	}
	want := []string{"Amlodipine 09:30 TAKEN", "Metformin 08:00 PENDING", "Metformin 20:00 PENDING"}
	if !reflect.DeepEqual(got, want) {
		t.Errorf("doses = %v, want %v", got, want)
	}
}

func TestListWithoutMedicationsIsEmpty(t *testing.T) {
	db := dbtest.Open(t)
	elder := dbtest.AddUser(t, db, "ELDER", "")
	medications, err := NewService(db, events.NoopPublisher{}).List(context.Background(), elder)
	if err != nil || medications == nil || len(medications) != 0 {
		t.Errorf("medications = %v, error = %v", medications, err)
	}
}

func TestListNeedsOnlyOneConnection(t *testing.T) {
	service, elder := newListService(t)
	service.db.SetMaxOpenConns(1)
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	if _, err := service.List(ctx, elder); err != nil {
		t.Fatal(err)
	}
}

func TestFortyConcurrentListsSucceed(t *testing.T) {
	service, elder := newListService(t)
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	start := make(chan struct{})
	var group sync.WaitGroup
	for range 40 {
		group.Go(func() {
			<-start
			for range 5 {
				if _, err := service.List(ctx, elder); err != nil {
					t.Error(err)
					return
				}
			}
		})
	}
	close(start)
	group.Wait()
}
