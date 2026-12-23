package main

import (
	"os"
	"path/filepath"
	"testing"
)

func TestLoadRecoversJSONLAndPreservesExplicitDisabledSources(t *testing.T) {
	dir := t.TempDir()
	sources := "{\"url\":\"https://enabled.example/\",\"category\":\"media\"}\n" +
		"{malformed record}\n" +
		"{\"url\":\"https://disabled.example/\",\"category\":\"media\",\"enabled\":false}\n"
	if err := os.WriteFile(filepath.Join(dir, "sources.jsonl"), []byte(sources), 0600); err != nil {
		t.Fatal(err)
	}
	articles := "{\"id\":\"https://example.org/1\",\"title\":\"first\",\"url\":\"https://example.org/1\"}\n" +
		"{malformed article}\n" +
		"{\"id\":\"https://example.org/2\",\"title\":\"second\",\"url\":\"https://example.org/2\"}\n"
	if err := os.WriteFile(filepath.Join(dir, "articles.jsonl"), []byte(articles), 0600); err != nil {
		t.Fatal(err)
	}

	s := &State{dataDir: dir, sources: map[string]Source{}, articles: map[string]Article{}}
	if err := s.load(); err != nil {
		t.Fatalf("load should recover around malformed records: %v", err)
	}
	if got := s.sources["https://enabled.example/"].Enabled; !got {
		t.Fatal("legacy source without enabled field should default to enabled")
	}
	if got := s.sources["https://disabled.example/"].Enabled; got {
		t.Fatal("explicitly disabled source must remain disabled")
	}
	if len(s.articles) != 2 {
		t.Fatalf("expected valid article records on both sides of malformed line, got %d", len(s.articles))
	}
}
