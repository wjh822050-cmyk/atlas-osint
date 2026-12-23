package main

import (
	"net/url"
	"testing"
)

func TestDiscoverRSSLink(t *testing.T) {
	base, _ := url.Parse("https://example.org/news")
	got := discoverLinks([]byte(`<html><head><link rel="alternate" type="application/rss+xml" href="/feed.xml"></head></html>`), base)
	if len(got) != 1 || got[0] != "https://example.org/feed.xml" {
		t.Fatalf("unexpected discovery result: %#v", got)
	}
}

func TestRejectNonHTTPURL(t *testing.T) {
	u, _ := url.Parse("file:///etc/passwd")
	if validatePublicURL(u) == nil {
		t.Fatal("expected non-http URL to be rejected")
	}
}
