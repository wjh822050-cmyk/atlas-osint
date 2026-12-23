package main

import (
	"context"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

func TestCollectionPersistsPaginationAndConditionalETag(t *testing.T) {
	var firstRequests, pageTwoRequests, pageThreeRequests int
	mux:=http.NewServeMux()
	mux.HandleFunc("/robots.txt",func(w http.ResponseWriter,r *http.Request){_,_=io.WriteString(w,"User-agent: *\nAllow: /\n")})
	mux.HandleFunc("/feed",func(w http.ResponseWriter,r *http.Request){
		firstRequests++
		if r.Header.Get("If-None-Match")=="\"feed-v1\"" {w.WriteHeader(http.StatusNotModified);return}
		w.Header().Set("ETag", "\"feed-v1\"")
		w.Header().Set("Content-Type","application/rss+xml")
		w.Header().Set("Link",`<https://atlas.test/page2>; rel="next"`)
		_,_=fmt.Fprint(w,`<rss><channel><item><title>Page one</title><link>https://atlas.test/item1</link></item></channel></rss>`)
	})
	mux.HandleFunc("/page2",func(w http.ResponseWriter,r *http.Request){
		pageTwoRequests++; w.Header().Set("Content-Type","application/rss+xml")
		w.Header().Set("Link",`<https://atlas.test/page3>; rel="next"`)
		_,_=fmt.Fprint(w,`<rss><channel><item><title>Page two</title><link>https://atlas.test/item2</link></item></channel></rss>`)
	})
	mux.HandleFunc("/page3",func(w http.ResponseWriter,r *http.Request){
		pageThreeRequests++; w.Header().Set("Content-Type","application/rss+xml")
		_,_=fmt.Fprint(w,`<rss><channel><item><title>Page three</title><link>https://atlas.test/item3</link></item></channel></rss>`)
	})
	server:=httptest.NewServer(mux); defer server.Close()
	s:=newIntegrationState(t,server)
	s.addSource("https://atlas.test/feed","test")
	s.collect(context.Background())
	if len(s.articleSnapshot())!=3 {t.Fatalf("expected 3 articles from 3 pages, got %d",len(s.articleSnapshot()))}
	src:=s.snapshot()[0]
	if !src.BackfillComplete || src.BackfillURL!="" || src.ETag!="\"feed-v1\"" {t.Fatalf("expected completed persisted backfill and ETag, got %#v",src)}
	if firstRequests!=1 || pageTwoRequests!=1 || pageThreeRequests!=1 {t.Fatalf("unexpected page request counts %d/%d/%d",firstRequests,pageTwoRequests,pageThreeRequests)}
	src.NextFetchAt=time.Time{}
	s.updateSource(src)
	s.robots=map[string]robotsPolicy{}
	s.collect(context.Background())
	if firstRequests!=2 {t.Fatalf("expected second conditional request, got %d",firstRequests)}
	if len(s.articleSnapshot())!=3 {t.Fatalf("304 refresh duplicated or removed items: %d",len(s.articleSnapshot()))}
	if s.snapshot()[0].HTTPStatus!=http.StatusNotModified {t.Fatalf("expected source status 304, got %d",s.snapshot()[0].HTTPStatus)}
	if pageTwoRequests!=1 || pageThreeRequests!=1 {t.Fatalf("completed historical backfill should not restart: %d/%d",pageTwoRequests,pageThreeRequests)}
}
