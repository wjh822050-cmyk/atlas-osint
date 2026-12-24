package main

import (
	"net/url"
	"testing"
	"time"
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

func TestDoNotTreatSitemapPagesAsFeedSources(t *testing.T) {
	base, _ := url.Parse("https://example.org/sitemap.xml")
	got := discoverLinks([]byte(`<urlset><url><loc>https://example.org/article/1</loc></url></urlset>`), base)
	if len(got) != 0 { t.Fatalf("ordinary sitemap pages must not become feed sources: %#v", got) }
}

func TestIgnoreSitemapLinkEvenWhenDeclaredInHTML(t *testing.T) {
	base, _ := url.Parse("https://example.org/")
	got := discoverLinks([]byte(`<link rel="sitemap" type="application/xml" href="/sitemap.xml"><link rel="alternate" type="application/rss+xml" href="/feed.xml">`), base)
	if len(got) != 1 || got[0] != "https://example.org/feed.xml" { t.Fatalf("only RSS/Atom links should be discovered: %#v", got) }
}

func TestParseFeedTime(t *testing.T) {
	got := parseFeedTime("Tue, 03 Jun 2008 11:05:30 GMT")
	if got.IsZero() || got.Year() != 2008 || got.Month() != time.June || got.Day() != 3 { t.Fatalf("unexpected parsed time: %v", got) }
}

func TestArticleSnapshotNewestFirst(t *testing.T) {
	newer := time.Date(2026, 12, 23, 10, 0, 0, 0, time.UTC)
	older := newer.Add(-time.Hour)
	s := &State{articles: map[string]Article{
		"old": {ID: "old", CollectedAt: newer, Published: older},
		"new": {ID: "new", CollectedAt: older, Published: newer},
		"fallback": {ID: "fallback", CollectedAt: newer.Add(-30 * time.Minute)},
	}}
	got := s.articleSnapshot()
	if len(got) != 3 || got[0].ID != "new" || got[1].ID != "fallback" || got[2].ID != "old" { t.Fatalf("articles are not newest-first: %#v", got) }
}

func TestRejectLoopbackIP(t *testing.T) {
	u, _ := url.Parse("http://127.0.0.1/")
	if validatePublicURL(u) == nil { t.Fatal("expected loopback address to be rejected") }
}

func TestManualRefreshBypassesNextFetchScheduleButNotDisabledSources(t *testing.T) {
	now := time.Date(2026, 12, 24, 12, 0, 0, 0, time.UTC)
	src := Source{URL:"https://example.org/feed", Enabled:true, NextFetchAt:now.Add(time.Hour)}
	if shouldCollectSource(src, false, now) {
		t.Fatal("scheduled collection must skip a source whose next-fetch time is in the future")
	}
	if !shouldCollectSource(src, true, now) {
		t.Fatal("manual refresh must force-check enabled sources")
	}
	src.Enabled = false
	if shouldCollectSource(src, true, now) {
		t.Fatal("manual refresh must not collect disabled sources")
	}
}
