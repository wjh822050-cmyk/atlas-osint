package main

import (
	"context"
	"encoding/json"
	"encoding/xml"
	"errors"
	"fmt"
	"io"
	"log"
	"net"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"
)

type Source struct {
	URL      string `json:"url"`
	Category string `json:"category"`
	DiscoveredAt time.Time `json:"discovered_at"`
	LastChecked time.Time `json:"last_checked,omitempty"`
}
type Article struct {
	ID string `json:"id"`
	Title string `json:"title"`
	URL string `json:"url"`
	Source string `json:"source"`
	Published time.Time `json:"published,omitempty"`
	CollectedAt time.Time `json:"collected_at"`
}
type State struct {
	mu sync.RWMutex
	sources map[string]Source
	articles map[string]Article
	dataDir string
	client *http.Client
}

type rss struct { Items []struct { Title string `xml:"title"`; Link string `xml:"link"`; GUID string `xml:"guid"`; PubDate string `xml:"pubDate"` } `xml:"channel>item"` }
type atom struct { Entries []struct { Title string `xml:"title"`; ID string `xml:"id"`; Updated string `xml:"updated"`; Links []struct { Href string `xml:"href,attr"`; Rel string `xml:"rel,attr"` } `xml:"link"` } `xml:"entry"` }

func main() {
	dir := env("ATLAS_DATA_DIR", "./data")
	if err := os.MkdirAll(dir, 0750); err != nil { log.Fatal(err) }
	s := &State{sources: map[string]Source{}, articles: map[string]Article{}, dataDir: dir}
	s.client = &http.Client{Timeout: duration("ATLAS_HTTP_TIMEOUT", 20*time.Second), CheckRedirect: func(req *http.Request, via []*http.Request) error {
		if len(via) >= 5 { return errors.New("redirect limit") }
		return validatePublicURL(req.URL)
	}}
	if err := s.load(); err != nil { log.Printf("load state: %v", err) }
	s.loadSeeds("/app/seeds.json")
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) { writeJSON(w, map[string]string{"status":"ok"}) })
	mux.HandleFunc("GET /api/v1/status", s.status)
	mux.HandleFunc("GET /api/v1/articles", s.listArticles)
	server := &http.Server{Addr: env("ATLAS_LISTEN_ADDR", ":8080"), Handler: mux, ReadHeaderTimeout: 5*time.Second}
	go s.run(context.Background())
	log.Printf("ATLAS cloud service listening on %s", server.Addr)
	log.Fatal(server.ListenAndServe())
}
func env(k, fallback string) string { if v:=os.Getenv(k); v!="" { return v }; return fallback }
func duration(k string, fallback time.Duration) time.Duration { if v:=os.Getenv(k); v!="" { if d,e:=time.ParseDuration(v); e==nil { return d } }; return fallback }
func writeJSON(w http.ResponseWriter, v any) { w.Header().Set("Content-Type","application/json"); _=json.NewEncoder(w).Encode(v) }
func (s *State) load() error {
	for name, target := range map[string]any{"sources.jsonl": &s.sources, "articles.jsonl": &s.articles} {
		f,e:=os.Open(filepath.Join(s.dataDir,name)); if errors.Is(e,os.ErrNotExist) { continue }; if e!=nil{return e}
		scan:=make([]byte,0,64*1024); _=scan
		dec:=json.NewDecoder(f)
		for { var raw json.RawMessage; if e=dec.Decode(&raw); e!=nil { break }
			switch m:=target.(type) { case *map[string]Source: var x Source; if json.Unmarshal(raw,&x)==nil { (*m)[x.URL]=x }; case *map[string]Article: var x Article; if json.Unmarshal(raw,&x)==nil { (*m)[x.ID]=x } }
		}
		_ = f.Close()
	}
	return nil
}
func (s *State) persist(name string, v any) {
	f,e:=os.OpenFile(filepath.Join(s.dataDir,name),os.O_CREATE|os.O_APPEND|os.O_WRONLY,0600); if e!=nil {log.Printf("persist %s: %v",name,e);return}
	defer f.Close(); if e=json.NewEncoder(f).Encode(v); e!=nil {log.Printf("persist %s: %v",name,e)}
}
func (s *State) loadSeeds(path string) {
	b,e:=os.ReadFile(path); if e!=nil { log.Printf("seed file: %v",e); return }
	var seeds []Source; if json.Unmarshal(b,&seeds)!=nil{return}
	for _,x:=range seeds { s.addSource(x.URL,x.Category) }
}
func (s *State) addSource(raw, category string) {
	u,e:=url.Parse(raw); if e!=nil || validatePublicURL(u)!=nil || (u.Scheme!="https" && u.Scheme!="http") {return}
	u.Fragment=""; key:=u.String()
	s.mu.Lock(); defer s.mu.Unlock()
	if _,ok:=s.sources[key]; ok{return}
	x:=Source{URL:key,Category:category,DiscoveredAt:time.Now().UTC()}; s.sources[key]=x; s.persist("sources.jsonl",x)
}
func validatePublicURL(u *url.URL) error {
	if u==nil || (u.Scheme!="https" && u.Scheme!="http") || u.Hostname()=="" {return errors.New("only http(s) URLs are allowed")}
	host:=strings.ToLower(u.Hostname())
	if host=="localhost" || strings.HasSuffix(host,".local") {return errors.New("local host blocked")}
	ips,e:=net.LookupIP(host); if e!=nil{return e}
	for _,ip:=range ips { if ip.IsPrivate() || ip.IsLoopback() || ip.IsLinkLocalUnicast() || ip.IsUnspecified() {return errors.New("non-public address blocked")} }
	return nil
}
func (s *State) fetch(ctx context.Context, raw string) ([]byte,string,error) {
	u,e:=url.Parse(raw); if e!=nil{return nil,"",e}; if e=validatePublicURL(u); e!=nil{return nil,"",e}
	req,e:=http.NewRequestWithContext(ctx,http.MethodGet,raw,nil); if e!=nil{return nil,"",e}
	req.Header.Set("User-Agent","ATLAS-OSINT/0.1 (+public-information research; respect robots.txt)")
	resp,e:=s.client.Do(req); if e!=nil{return nil,"",e}; defer resp.Body.Close()
	if resp.StatusCode<200 || resp.StatusCode>=300{return nil,resp.Header.Get("Content-Type"),fmt.Errorf("HTTP %d",resp.StatusCode)}
	b,e:=io.ReadAll(io.LimitReader(resp.Body,4<<20)); return b,resp.Header.Get("Content-Type"),e
}
func (s *State) run(ctx context.Context) {
	s.discover(ctx); s.collect(ctx)
	d:=duration("ATLAS_DISCOVERY_INTERVAL",12*time.Hour); c:=duration("ATLAS_COLLECTION_INTERVAL",15*time.Minute)
	dt,ct:=time.NewTicker(d),time.NewTicker(c); defer dt.Stop(); defer ct.Stop()
	for { select { case <-ctx.Done():return; case <-dt.C:s.discover(ctx); case <-ct.C:s.collect(ctx) } }
}
func (s *State) snapshot() []Source { s.mu.RLock(); defer s.mu.RUnlock(); out:=make([]Source,0,len(s.sources)); for _,v:=range s.sources{out=append(out,v)}; return out }
func (s *State) discover(ctx context.Context) {
	for _,src:=range s.snapshot() {
		body,_,e:=s.fetch(ctx,src.URL); if e!=nil {log.Printf("discovery %s: %v",src.URL,e);continue}
		base,_:=url.Parse(src.URL)
		for _,candidate:=range discoverLinks(body,base) { s.addSource(candidate,src.Category) }
	}
	log.Printf("discovery complete: %d sources",len(s.snapshot()))
}
func discoverLinks(body []byte, base *url.URL) []string {
	text:=string(body); found:=map[string]bool{}
	for _,tag:=range strings.Split(text,">") {
		lower:=strings.ToLower(tag)
		if strings.Contains(lower,"application/rss+xml") || strings.Contains(lower,"application/atom+xml") || strings.Contains(lower,"sitemap") {
			i:=strings.Index(lower,"href="); if i>=0 { v:=strings.Trim(strings.TrimSpace(tag[i+5:]),"'\" "); if j:=strings.IndexAny(v," '\""); j>=0 {v=v[:j]}; if u,e:=base.Parse(v); e==nil {found[u.String()]=true} }
		}
	}
	if strings.Contains(text,"<urlset") || strings.Contains(text,"<sitemapindex") {
		var x struct { URLs []struct{ Loc string `xml:"loc"` } `xml:"url"`; Maps []struct{Loc string `xml:"loc"`} `xml:"sitemap"` }
		if xml.Unmarshal(body,&x)==nil { for _,v:=range x.URLs { if u,e:=url.Parse(v.Loc);e==nil && u.Host==base.Host {found[u.String()]=true} }; for _,v:=range x.Maps {found[v.Loc]=true} }
	}
	out:=make([]string,0,len(found)); for v:=range found {out=append(out,v)}; return out
}
func (s *State) collect(ctx context.Context) {
	for _,src:=range s.snapshot() {
		body,_,e:=s.fetch(ctx,src.URL); if e!=nil {continue}
		var items []Article
		if xml.Unmarshal(body,&rss{})==nil { var x rss; if xml.Unmarshal(body,&x)==nil { for _,v:=range x.Items { link:=v.Link;if link==""{link=v.GUID}; items=append(items,Article{Title:strings.TrimSpace(v.Title),URL:link,Source:src.URL,CollectedAt:time.Now().UTC()}) } } }
		var ax atom; if xml.Unmarshal(body,&ax)==nil { for _,v:=range ax.Entries { link:=v.ID; for _,l:=range v.Links {if l.Rel==""||l.Rel=="alternate"{link=l.Href;break}}; items=append(items,Article{Title:strings.TrimSpace(v.Title),URL:link,Source:src.URL,CollectedAt:time.Now().UTC()}) } }
		for _,a:=range items { if a.Title==""||a.URL==""{continue}; a.ID=a.URL; s.mu.Lock(); if _,ok:=s.articles[a.ID];!ok {s.articles[a.ID]=a;s.persist("articles.jsonl",a)}; s.mu.Unlock() }
	}
	log.Printf("collection complete: %d articles",len(s.articleSnapshot()))
}
func (s *State) articleSnapshot() []Article {s.mu.RLock();defer s.mu.RUnlock();out:=make([]Article,0,len(s.articles));for _,v:=range s.articles{out=append(out,v)};return out}
func (s *State) status(w http.ResponseWriter,r *http.Request) {writeJSON(w,map[string]any{"service":"ATLAS OSINT Cloud","status":"running","sources":len(s.snapshot()),"articles":len(s.articleSnapshot()),"last_checked":time.Now().UTC()})}
func (s *State) listArticles(w http.ResponseWriter,r *http.Request) {out:=s.articleSnapshot();if len(out)>200{out=out[len(out)-200:]};writeJSON(w,map[string]any{"items":out,"count":len(out)})}
