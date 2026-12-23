package main

import (
	"context"
	"errors"
	"path/filepath"
	"os"
	"testing"
	"time"
)

func TestPersistentQueueRestoresPendingAndProcessingTasks(t *testing.T) {
	path := filepath.Join(t.TempDir(), "queue.jsonl")
	q, err := openPersistentQueue(path); if err != nil { t.Fatal(err) }
	if added, err := q.Enqueue("https://example.org/a", 1); err != nil || !added { t.Fatalf("enqueue: added=%v err=%v", added, err) }
	if added, err := q.Enqueue("https://example.org/a", 1); err != nil || added { t.Fatalf("duplicate enqueue: added=%v err=%v", added, err) }
	task, ok, err := q.Claim(time.Now()); if err != nil || !ok { t.Fatalf("claim: ok=%v err=%v", ok, err) }
	if task.Status != "processing" { t.Fatalf("expected processing, got %s", task.Status) }
	if err := q.Close(); err != nil { t.Fatal(err) }
	q, err = openPersistentQueue(path); if err != nil { t.Fatal(err) }; defer q.Close()
	task, ok, err = q.Claim(time.Now()); if err != nil || !ok { t.Fatalf("recovered claim: ok=%v err=%v", ok, err) }
	if task.Attempts != 0 { t.Fatalf("unexpected attempts after crash recovery: %d", task.Attempts) }
	if err := q.Complete(task.URL, time.Now()); err != nil { t.Fatal(err) }
	if added, err := q.Enqueue(task.URL, 1); err != nil || added { t.Fatalf("completed task should not be re-enqueued: added=%v err=%v", added, err) }
}

func TestPersistentQueueRetryBackoffAndDeadLetter(t *testing.T) {
	q, err := openPersistentQueue(filepath.Join(t.TempDir(), "queue.jsonl")); if err != nil { t.Fatal(err) }; defer q.Close()
	_, _ = q.Enqueue("https://example.org/retry", 0)
	now := time.Now().UTC()
	for attempt := 1; attempt < queueMaxAttempts; attempt++ {
		task, ok, err := q.Claim(now); if err != nil || !ok { t.Fatalf("claim attempt %d: %v %v", attempt, ok, err) }
		if err := q.Retry(task.URL, "temporary failure", now); err != nil { t.Fatal(err) }
		if _, ok, err := q.Claim(now); err != nil || ok { t.Fatalf("task should wait for backoff: ok=%v err=%v", ok, err) }
		now = now.Add(24*time.Hour)
	}
	task, ok, err := q.Claim(now); if err != nil || !ok { t.Fatalf("final claim: %v %v", ok, err) }
	if err := q.Retry(task.URL, "permanent failure", now); err != nil { t.Fatal(err) }
	if _, ok, err := q.Claim(now.Add(24*time.Hour)); err != nil || ok { t.Fatalf("dead task must not be claimed: %v %v", ok, err) }
}

func TestPersistentHostScheduleSurvivesRestartAndHonorsCancellation(t *testing.T) {
	path := filepath.Join(t.TempDir(), "queue.jsonl")
	q, err := openPersistentQueue(path); if err != nil { t.Fatal(err) }
	if err := q.ReserveHost(context.Background(), "https://example.org", time.Second); err != nil { t.Fatal(err) }
	if err := q.Close(); err != nil { t.Fatal(err) }
	q, err = openPersistentQueue(path); if err != nil { t.Fatal(err) }; defer q.Close()
	ctx, cancel := context.WithCancel(context.Background()); cancel()
	err = q.ReserveHost(ctx, "https://example.org", time.Second)
	if !errors.Is(err, context.Canceled) { t.Fatalf("expected cancellation, got %v", err) }
}

func TestPersistentQueueRevisitsCompletedPagesAfterInterval(t *testing.T) {
	q, err := openPersistentQueue(filepath.Join(t.TempDir(), "queue.jsonl")); if err != nil { t.Fatal(err) }; defer q.Close()
	url := "https://example.org/revisit"
	if _, err := q.Enqueue(url, 0); err != nil { t.Fatal(err) }
	task, ok, err := q.Claim(time.Now()); if err != nil || !ok { t.Fatalf("claim: %v %v", ok, err) }
	if err := q.Complete(task.URL, time.Now().Add(-queueRevisitInterval-time.Minute)); err != nil { t.Fatal(err) }
	if added, err := q.Enqueue(url, 0); err != nil || !added { t.Fatalf("stale completed page should be revisited: added=%v err=%v", added, err) }
}

func TestPersistentQueueTruncatesOnlyTornFinalJournalRecord(t *testing.T) {
	path:=filepath.Join(t.TempDir(),"queue.jsonl")
	q,err:=openPersistentQueue(path);if err!=nil {t.Fatal(err)}
	if _,err:=q.Enqueue("https://example.org/durable",0);err!=nil {t.Fatal(err)}
	task,ok,err:=q.Claim(time.Now());if err!=nil || !ok {t.Fatalf("claim: %v %v",ok,err)}
	if err:=q.Complete(task.URL,time.Now());err!=nil {t.Fatal(err)}
	if err:=q.Close();err!=nil {t.Fatal(err)}
	f,err:=os.OpenFile(path,os.O_APPEND|os.O_WRONLY,0600);if err!=nil {t.Fatal(err)}
	if _,err:=f.WriteString("{\\"type\\":\\"task\\",\\"task\\":");err!=nil {t.Fatal(err)}
	if err:=f.Close();err!=nil {t.Fatal(err)}
	q,err=openPersistentQueue(path);if err!=nil {t.Fatal(err)};defer q.Close()
	if got:=q.tasks[task.URL].Status;got!="done" {t.Fatalf("valid record lost during recovery: status=%q",got)}
	contents,err:=os.ReadFile(path);if err!=nil {t.Fatal(err)}
	if len(contents)==0 || contents[len(contents)-1]!='\\n' {t.Fatal("incomplete trailing record was not truncated")}
}
