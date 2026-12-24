package main

import (
	"path/filepath"
	"os"
	"testing"
	"time"
)

func TestSQLiteTimelineUsesStableCursorPages(t *testing.T) {
	db, err := openArticleDB(t.TempDir())
	if err != nil { t.Fatal(err) }
	defer db.Close()

	base := time.Date(2026, 12, 24, 10, 0, 0, 0, time.UTC)
	for _, item := range []Article{
		{ID:"c", URL:"https://example.org/c", Title:"C", Published:base.Add(-2*time.Minute), CollectedAt:base},
		{ID:"b", URL:"https://example.org/b", Title:"B", Published:base.Add(-time.Minute), CollectedAt:base},
		{ID:"a", URL:"https://example.org/a", Title:"A", Published:base, CollectedAt:base},
	} {
		inserted, err := insertArticleIfNew(db, item)
		if err != nil || !inserted { t.Fatalf("insert %s: inserted=%v err=%v", item.ID, inserted, err) }
	}
	duplicate, err := insertArticleIfNew(db, Article{ID:"b", URL:"https://example.org/b", Title:"duplicate", Published:base})
	if err != nil || duplicate { t.Fatalf("duplicate insert: inserted=%v err=%v", duplicate, err) }

	first, err := listArticlePage(db, 2, "")
	if err != nil { t.Fatal(err) }
	if first.Total != 3 || len(first.Items) != 2 || !first.HasMore || first.Items[0].ID != "a" || first.Items[1].ID != "b" {
		t.Fatalf("unexpected first page: %#v", first)
	}
	second, err := listArticlePage(db, 2, first.NextCursor)
	if err != nil { t.Fatal(err) }
	if len(second.Items) != 1 || second.Items[0].ID != "c" || second.HasMore {
		t.Fatalf("unexpected second page: %#v", second)
	}
}

func TestSQLiteLegacyJSONLImportIsIdempotent(t *testing.T) {
	dir := t.TempDir()
	db, err := openArticleDB(dir)
	if err != nil { t.Fatal(err) }
	defer db.Close()
	legacy := filepath.Join(dir, "articles.jsonl")
	data := "{\"id\":\"legacy-1\",\"title\":\"Imported\",\"url\":\"https://example.org/1\",\"collected_at\":\"2026-12-24T10:00:00Z\"}\n"
	if err := os.WriteFile(legacy, []byte(data), 0600); err != nil { t.Fatal(err) }
	if err := importLegacyArticles(db, legacy); err != nil { t.Fatal(err) }
	if err := importLegacyArticles(db, legacy); err != nil { t.Fatal(err) }
	page, err := listArticlePage(db, 10, "")
	if err != nil { t.Fatal(err) }
	if page.Total != 1 || len(page.Items) != 1 || page.Items[0].ID != "legacy-1" { t.Fatalf("legacy import mismatch: %#v", page) }
}
