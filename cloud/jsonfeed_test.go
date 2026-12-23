package main

import "testing"

func TestParseJSONFeed(t *testing.T) {
 body:=[]byte(`{"version":"https://jsonfeed.org/version/1.1","items":[{"id":"one","url":"/story/1","title":"A public report","summary":"Summary","content_text":"Full body","date_published":"2026-12-23T10:00:00Z","authors":[{"name":"Reporter"}]}]}`)
 got:=parseJSONFeed(body,"https://example.org/feed.json")
 if len(got)!=1 || got[0].URL!="https://example.org/story/1" || got[0].Body!="Full body" || got[0].Author!="Reporter" {t.Fatalf("unexpected JSON Feed result: %#v",got)}
}
