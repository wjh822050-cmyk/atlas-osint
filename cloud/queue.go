package main

import (
	"bufio"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"os"
	"strings"
	"sync"
	"time"
)

const (
	queueMaxTasks = 20000
	queueMaxAttempts = 8
	queueLease = 2 * time.Minute
	queueRevisitInterval = 6 * time.Hour
)

type pageTask struct {
	URL string `json:"url"`
	Depth int `json:"depth"`
	Status string `json:"status"`
	Attempts int `json:"attempts"`
	NextAttemptAt time.Time `json:"next_attempt_at,omitempty"`
	LeaseUntil time.Time `json:"lease_until,omitempty"`
	LastError string `json:"last_error,omitempty"`
	UpdatedAt time.Time `json:"updated_at"`
}

type queueEvent struct {
	Type string `json:"type"`
	Task *pageTask `json:"task,omitempty"`
	Host string `json:"host,omitempty"`
	NextAt time.Time `json:"next_at,omitempty"`
}

type PersistentQueue struct {
	mu sync.Mutex
	path string
	file *os.File
	tasks map[string]pageTask
	hostNext map[string]time.Time
}

func openPersistentQueue(path string) (*PersistentQueue, error) {
	if err := os.MkdirAll(filepathDir(path), 0750); err != nil { return nil, err }
	q := &PersistentQueue{path:path, tasks:map[string]pageTask{}, hostNext:map[string]time.Time{}}
	f, err := os.OpenFile(path, os.O_CREATE|os.O_RDWR, 0600)
	if err != nil { return nil, err }
	reader := bufio.NewReader(f)
	var validOffset int64
	for {
		line, readErr := reader.ReadString('\n')
		if len(line) > 0 && strings.HasSuffix(line, "\n") {
			var ev queueEvent
			if decodeErr := json.Unmarshal([]byte(strings.TrimSpace(line)), &ev); decodeErr != nil { _ = f.Close(); return nil, fmt.Errorf("decode queue journal: %w", decodeErr) }
			q.apply(ev)
			validOffset += int64(len(line))
		} else if len(line) > 0 {
			// Drop only a torn final record; all preceding fsynced events remain intact.
			if truncateErr := f.Truncate(validOffset); truncateErr != nil { _ = f.Close(); return nil, truncateErr }
		}
		if readErr == io.EOF { break }
		if readErr != nil { _ = f.Close(); return nil, readErr }
	}
	_ = f.Close()
	// A task left in processing state by a crash is immediately eligible again.
	for key, task := range q.tasks {
		if task.Status == "processing" {
			task.Status = "pending"; task.LeaseUntil = time.Time{}; task.UpdatedAt = time.Now().UTC()
			if err := q.appendLocked(queueEvent{Type:"task", Task:&task}); err != nil { return nil, err }
			q.tasks[key] = task
		}
	}
	q.file, err = os.OpenFile(path, os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0600)
	if err != nil { return nil, err }
	return q, nil
}

func filepathDir(path string) string {
	if i := strings.LastIndexAny(path, "/\\"); i >= 0 { if i == 0 { return path[:1] }; return path[:i] }
	return "."
}

func (q *PersistentQueue) apply(ev queueEvent) {
	switch ev.Type {
	case "task":
		if ev.Task != nil { q.tasks[ev.Task.URL] = *ev.Task }
	case "host":
		if ev.Host != "" { q.hostNext[ev.Host] = ev.NextAt }
	}
}

func (q *PersistentQueue) appendLocked(ev queueEvent) error {
	b, err := json.Marshal(ev); if err != nil { return err }
	b = append(b, '\n')
	if q.file == nil {
		f, openErr := os.OpenFile(q.path, os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0600)
		if openErr != nil { return openErr }
		defer f.Close()
		if _, err = f.Write(b); err != nil { return err }
		return f.Sync()
	}
	n, writeErr := q.file.Write(b); if writeErr != nil { return writeErr }; if n != len(b) { return io.ErrShortWrite }
	return q.file.Sync()
}

func (q *PersistentQueue) Enqueue(rawURL string, depth int) (bool, error) {
	q.mu.Lock(); defer q.mu.Unlock()
	now := time.Now().UTC()
	if existing, ok := q.tasks[rawURL]; ok && existing.Status != "dead" {
		if existing.Status != "done" || now.Sub(existing.UpdatedAt) < queueRevisitInterval { return false, nil }
	}
	pending := 0
	for _, task := range q.tasks { if task.Status == "pending" || task.Status == "processing" { pending++ } }
	if pending >= queueMaxTasks { return false, fmt.Errorf("crawler queue limit reached (%d)", queueMaxTasks) }
	task := pageTask{URL:rawURL, Depth:depth, Status:"pending", UpdatedAt:now}
	if err := q.appendLocked(queueEvent{Type:"task", Task:&task}); err != nil { return false, err }
	q.tasks[rawURL] = task
	return true, nil
}

func (q *PersistentQueue) Claim(now time.Time) (pageTask, bool, error) {
	q.mu.Lock(); defer q.mu.Unlock()
	var selected pageTask
	found := false
	for _, task := range q.tasks {
		eligible := task.Status == "pending" && !task.NextAttemptAt.After(now)
		if eligible && (!found || task.UpdatedAt.Before(selected.UpdatedAt)) { selected = task; found = true }
	}
	if !found { return pageTask{}, false, nil }
	selected.Status = "processing"; selected.LeaseUntil = now.Add(queueLease); selected.UpdatedAt = now
	if err := q.appendLocked(queueEvent{Type:"task", Task:&selected}); err != nil { return pageTask{}, false, err }
	q.tasks[selected.URL] = selected
	return selected, true, nil
}

func (q *PersistentQueue) Complete(rawURL string, now time.Time) error {
	q.mu.Lock(); defer q.mu.Unlock()
	task, ok := q.tasks[rawURL]; if !ok { return fmt.Errorf("unknown crawler task %s", rawURL) }
	task.Status = "done"; task.LeaseUntil = time.Time{}; task.NextAttemptAt = time.Time{}; task.LastError = ""; task.UpdatedAt = now
	if err := q.appendLocked(queueEvent{Type:"task", Task:&task}); err != nil { return err }
	q.tasks[rawURL] = task
	return nil
}

func (q *PersistentQueue) Retry(rawURL, reason string, now time.Time) error {
	q.mu.Lock(); defer q.mu.Unlock()
	task, ok := q.tasks[rawURL]; if !ok { return fmt.Errorf("unknown crawler task %s", rawURL) }
	task.Attempts++; task.LastError = reason; task.LeaseUntil = time.Time{}; task.UpdatedAt = now
	if task.Attempts >= queueMaxAttempts { task.Status = "dead"; task.NextAttemptAt = time.Time{} } else {
		task.Status = "pending"
		backoff := time.Second * time.Duration(1<<min(task.Attempts, 10))
		if backoff > 6*time.Hour { backoff = 6*time.Hour }
		task.NextAttemptAt = now.Add(backoff)
	}
	if err := q.appendLocked(queueEvent{Type:"task", Task:&task}); err != nil { return err }
	q.tasks[rawURL] = task
	return nil
}

func (q *PersistentQueue) ReserveHost(ctx context.Context, host string, delay time.Duration) error {
	if delay < time.Second { delay = time.Second }
	q.mu.Lock()
	now := time.Now()
	previous := q.hostNext[host]
	wait := time.Duration(0)
	if previous.After(now) { wait = previous.Sub(now) }
	next := now.Add(wait + delay)
	if err := q.appendLocked(queueEvent{Type:"host", Host:host, NextAt:next}); err != nil { q.mu.Unlock(); return err }
	q.hostNext[host] = next
	q.mu.Unlock()
	if wait <= 0 { return nil }
	timer := time.NewTimer(wait); defer timer.Stop()
	select { case <-ctx.Done(): return ctx.Err(); case <-timer.C: return nil }
}

func (q *PersistentQueue) Close() error {
	q.mu.Lock(); defer q.mu.Unlock()
	if q.file == nil { return nil }
	err := q.file.Sync()
	closeErr := q.file.Close(); q.file = nil
	if err != nil { return err }
	return closeErr
}
