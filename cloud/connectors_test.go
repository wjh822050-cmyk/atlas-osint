package main

import (
	"strings"
	"testing"
)

func TestSourceConnectorRegistrySupportsMultiplePublicFormats(t *testing.T) {
	tests:=[]struct{
		name string
		contentType string
		source string
		body string
		wantTitle string
		wantURL string
	}{
		{
			name:"RSS",contentType:"application/rss+xml",source:"https://feeds.example.org/news",
			body:`<?xml version="1.0"?><rss><channel><item><title>RSS headline</title><link>https://news.example.org/a</link><description>RSS summary</description></item></channel></rss>`,
			wantTitle:"RSS headline",wantURL:"https://news.example.org/a",
		},
		{
			name:"Atom",contentType:"application/atom+xml",source:"https://feeds.example.org/atom",
			body:`<?xml version="1.0"?><feed xmlns="http://www.w3.org/2005/Atom"><entry><title>Atom headline</title><id>https://news.example.org/b</id><summary>Atom summary</summary></entry></feed>`,
			wantTitle:"Atom headline",wantURL:"https://news.example.org/b",
		},
		{
			name:"JSON Feed",contentType:"application/feed+json",source:"https://feeds.example.org/json",
			body:`{"version":"https://jsonfeed.org/version/1.1","items":[{"id":"item-1","url":"https://news.example.org/c","title":"JSON Feed headline","content_text":"Feed body"}]}`,
			wantTitle:"JSON Feed headline",wantURL:"https://news.example.org/c",
		},
		{
			name:"JSON API",contentType:"application/json",source:"https://api.example.org/news",
			body:`{"data":{"articles":[{"headline":"API headline","url":"/d","description":"API summary","published_at":"2026-12-23T10:00:00Z"}]}}`,
			wantTitle:"API headline",wantURL:"https://api.example.org/d",
		},
		{
			name:"JSON-LD",contentType:"text/html; charset=utf-8",source:"https://news.example.org/e",
			body:`<html><script type="application/ld+json">{"@type":"NewsArticle","headline":"Structured headline","url":"https://news.example.org/e","description":"Structured summary"}</script></html>`,
			wantTitle:"Structured headline",wantURL:"https://news.example.org/e",
		},
		{
			name:"CSV",contentType:"text/csv",source:"https://data.example.org/report.csv",
			body:"title,url,description,published_at\nCSV headline,https://news.example.org/f,CSV summary,2026-12-23T10:00:00Z\n",
			wantTitle:"CSV headline",wantURL:"https://news.example.org/f",
		},
		{
			name:"iCalendar",contentType:"text/calendar",source:"https://events.example.org/calendar.ics",
			body:"BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nSUMMARY:Calendar event\r\nURL:https://events.example.org/g\r\nDESCRIPTION:Event description\r\nDTSTART:20261223T100000Z\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n",
			wantTitle:"Calendar event",wantURL:"https://events.example.org/g",
		},
		{
			name:"HTML",contentType:"text/html",source:"https://news.example.org/h",
			body:"<html><head><title>HTML headline</title></head><body><article>"+strings.Repeat("Public article text ",12)+"</article></body></html>",
			wantTitle:"HTML headline",wantURL:"https://news.example.org/h",
		},
	}
	for _,tc:=range tests {
		t.Run(tc.name,func(t *testing.T){
			items:=parseWithConnectors([]byte(tc.body),tc.contentType,tc.source)
			if len(items)==0 {t.Fatal("no connector produced an article")}
			found:=false
			for _,item:=range items {if item.Title==tc.wantTitle && item.URL==tc.wantURL {found=true;break}}
			if !found {t.Fatalf("expected normalized article %q at %q, got %#v",tc.wantTitle,tc.wantURL,items)}
		})
	}
}

func TestJSONConnectorIgnoresUnstructuredPayload(t *testing.T) {
	items:=parseWithConnectors([]byte(`{"status":"ok","count":3}`),"application/json","https://api.example.org/status")
	if len(items)!=0 {t.Fatalf("expected no articles from metadata-only JSON, got %#v",items)}
}

func TestConnectorRegistryHasUniqueNames(t *testing.T) {
	seen:=map[string]bool{}
	for _,connector:=range defaultSourceConnectors {
		if connector.Name()=="" {t.Fatal("connector has empty name")}
		if seen[connector.Name()] {t.Fatalf("duplicate connector name %q",connector.Name())}
		seen[connector.Name()]=true
	}
}
