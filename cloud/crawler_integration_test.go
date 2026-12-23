package main

import (
	"context"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

type rewriteTransport struct {
	base *url.URL
	next http.RoundTripper
}
func (rt rewriteTransport) RoundTrip(req *http.Request) (*http.Response,error) {
	clone:=req.Clone(req.Context())
	u:=*req.URL
	u.Scheme=rt.base.Scheme
	u.Host=rt.base.Host
	clone.URL=&u
	clone.Host=rt.base.Host
	return rt.next.RoundTrip(clone)
}

func newIntegrationState(t *testing.T, server *httptest.Server) *State {
	t.Helper()
	base,err:=url.Parse(server.URL); if err!=nil {t.Fatal(err)}
	dir:=t.TempDir()
	queue,err:=openPersistentQueue(filepath.Join(dir,"crawler-queue.jsonl")); if err!=nil {t.Fatal(err)}
	t.Cleanup(func(){_ = queue.Close()})
	return &State{
		sources:map[string]Source{}, articles:map[string]Article{}, dataDir:dir,
		pageSeen:map[string]bool{}, robots:map[string]robotsPolicy{}, hostNext:map[string]time.Time{},
		queue:queue, validateURL:func(*url.URL) error{return nil},
		client:&http.Client{Timeout:2*time.Second,Transport:rewriteTransport{base:base,next:http.DefaultTransport}},
	}
}

func TestCrawlerHTTPIntegrationCollectsSitemapAndArticle(t *testing.T) {
	story := "<html><head><title>Integrated public report</title><meta name=\"description\" content=\"Integration summary\"></head><body><article>"+strings.Repeat("Verified public information ",12)+"</article></body></html>"
	mux:=http.NewServeMux()
	mux.HandleFunc("/robots.txt",func(w http.ResponseWriter,r *http.Request){_,_=io.WriteString(w,"User-agent: *\nAllow: /\nSitemap: https://atlas.test/sitemap.xml\n")})
	mux.HandleFunc("/sitemap.xml",func(w http.ResponseWriter,r *http.Request){w.Header().Set("Content-Type","application/xml");_,_=io.WriteString(w,"<urlset><url><loc>https://atlas.test/story</loc></url></urlset>")})
	mux.HandleFunc("/story",func(w http.ResponseWriter,r *http.Request){w.Header().Set("Content-Type","text/html");_,_=io.WriteString(w,story)})
	server:=httptest.NewServer(mux);defer server.Close()
	s:=newIntegrationState(t,server)
	s.addSource("https://atlas.test/","test")
	s.crawlPages(context.Background())
	if len(s.articles)!=1 {t.Fatalf("expected one collected article, got %d",len(s.articles))}
	article:=s.articles["https://atlas.test/story"]
	if article.Title!="Integrated public report" || !strings.Contains(article.Body,"Verified public information") {t.Fatalf("unexpected article: %#v",article)}
	persisted,err:=os.ReadFile(filepath.Join(s.dataDir,"articles.jsonl"));if err!=nil {t.Fatal(err)}
	if !strings.Contains(string(persisted),"Integrated public report") {t.Fatalf("article was not persisted: %s",persisted)}
}

func TestCrawlerRetriesAfterHTTPFailureAndRecoversAfterRestart(t *testing.T) {
	var attempts atomic.Int32
	mux:=http.NewServeMux()
	mux.HandleFunc("/robots.txt",func(w http.ResponseWriter,r *http.Request){_,_=io.WriteString(w,"User-agent: *\nAllow: /\n")})
	mux.HandleFunc("/story",func(w http.ResponseWriter,r *http.Request){
		if attempts.Add(1)==1 {http.Error(w,"temporary upstream failure",http.StatusServiceUnavailable);return}
		w.Header().Set("Content-Type","text/html")
		_,_=fmt.Fprintf(w,"<html><head><title>Recovered article</title></head><body><article>%s</article></body></html>",strings.Repeat("Recovered public report ",12))
	})
	server:=httptest.NewServer(mux);defer server.Close()
	s:=newIntegrationState(t,server)
	queuePath:=filepath.Join(s.dataDir,"crawler-queue.jsonl")
	if _,err:=s.queue.Enqueue("https://atlas.test/story",0);err!=nil {t.Fatal(err)}
	s.crawlPages(context.Background())
	if task:=s.queue.tasks["https://atlas.test/story"];task.Status!="pending" || task.Attempts!=1 {t.Fatalf("expected retry-pending task after 503, got %#v",task)}
	if err:=s.queue.Close();err!=nil {t.Fatal(err)}
	q,err:=openPersistentQueue(queuePath);if err!=nil {t.Fatal(err)}
	t.Cleanup(func(){_ = q.Close()})
	s.queue=q
	// Make the persisted retry eligible immediately to keep the test deterministic.
	q.mu.Lock();task:=q.tasks["https://atlas.test/story"];task.NextAttemptAt=time.Now().Add(-time.Second);task.UpdatedAt=time.Now().Add(-time.Second);if err:=q.appendLocked(queueEvent{Type:"task",Task:&task});err!=nil {q.mu.Unlock();t.Fatal(err)};q.tasks[task.URL]=task;q.mu.Unlock()
	s.robots=map[string]robotsPolicy{}
	s.crawlPages(context.Background())
	if attempts.Load()!=2 {t.Fatalf("expected one retry request after restart, got %d requests",attempts.Load())}
	if task:=q.tasks["https://atlas.test/story"];task.Status!="done" || task.Attempts!=1 {t.Fatalf("expected recovered task to complete, got %#v",task)}
	if _,ok:=s.articles["https://atlas.test/story"];!ok {t.Fatal("recovered crawl did not persist article")}
}

func TestCrawlerContextCancellationDuringHostWait(t *testing.T) {
	q,err:=openPersistentQueue(filepath.Join(t.TempDir(),"queue.jsonl"));if err!=nil {t.Fatal(err)};defer q.Close()
	if err:=q.ReserveHost(context.Background(),"atlas.test",time.Second);err!=nil {t.Fatal(err)}
	ctx,cancel:=context.WithCancel(context.Background());cancel()
	started:=time.Now()
	err=q.ReserveHost(ctx,"atlas.test",time.Second)
	if err!=context.Canceled {t.Fatalf("expected context cancellation, got %v",err)}
	if time.Since(started)>100*time.Millisecond {t.Fatal("canceled host wait did not return promptly")}
}

func TestCollectionHTTPIntegrationDispatchesCSVAndJSONConnectors(t *testing.T) {
	mux:=http.NewServeMux()
	mux.HandleFunc("/robots.txt",func(w http.ResponseWriter,r *http.Request){_,_=io.WriteString(w,"User-agent: *\\nAllow: /\\n")})
	mux.HandleFunc("/data.csv",func(w http.ResponseWriter,r *http.Request){w.Header().Set("Content-Type","text/csv");_,_=io.WriteString(w,"title,url,description\\nCSV dataset item,https://atlas.test/csv-item,CSV source body\\n")})
	mux.HandleFunc("/api.json",func(w http.ResponseWriter,r *http.Request){w.Header().Set("Content-Type","application/json");_,_=io.WriteString(w,`{"results":[{"headline":"JSON API item","url":"https://atlas.test/json-item","summary":"JSON source body"}]}`)})
	server:=httptest.NewServer(mux);defer server.Close()
	s:=newIntegrationState(t,server)
	s.addSource("https://atlas.test/data.csv","dataset")
	s.addSource("https://atlas.test/api.json","api")
	s.collect(context.Background())
	if len(s.articles)!=2 {t.Fatalf("expected two normalized connector articles, got %d: %#v",len(s.articles),s.articles)}
	if _,ok:=s.articles["https://atlas.test/csv-item"];!ok {t.Fatal("CSV connector result missing")}
	if _,ok:=s.articles["https://atlas.test/json-item"];!ok {t.Fatal("JSON connector result missing")}
}
