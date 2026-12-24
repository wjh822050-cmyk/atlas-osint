package main

import (
	"context"
	"database/sql"
	"bufio"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log"
	"net"
	"net/http"
	"net/url"
	"os"
	"os/signal"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"syscall"
	"sync"
	"time"
)

type Source struct {
	URL string `json:"url"`
	Category string `json:"category"`
	Adapter string `json:"adapter,omitempty"`
	Platform string `json:"platform,omitempty"`
	ResourceType string `json:"resource_type,omitempty"`
	DiscoveredAt time.Time `json:"discovered_at"`
	LastChecked time.Time `json:"last_checked,omitempty"`
	LastAttempt time.Time `json:"last_attempt,omitempty"`
	LastSuccess time.Time `json:"last_success,omitempty"`
	LastError string `json:"last_error,omitempty"`
	FailureCount int `json:"failure_count,omitempty"`
	HTTPStatus int `json:"http_status,omitempty"`
	ETag string `json:"etag,omitempty"`
	LastModified string `json:"last_modified,omitempty"`
	NextFetchAt time.Time `json:"next_fetch_at,omitempty"`
	BackfillURL string `json:"backfill_url,omitempty"`
	BackfillComplete bool `json:"backfill_complete,omitempty"`
	PagesFetched int `json:"pages_fetched,omitempty"`
	ItemsFetched int `json:"items_fetched,omitempty"`
	Enabled bool `json:"enabled"`
}
type Article struct {
	ID string `json:"id"`
	Title string `json:"title"`
	Summary string `json:"summary,omitempty"`
	Body string `json:"body,omitempty"`
	Author string `json:"author,omitempty"`
	URL string `json:"url"`
	Source string `json:"source"`
	Platform string `json:"platform,omitempty"`
	ResourceType string `json:"resource_type,omitempty"`
	MediaURL string `json:"media_url,omitempty"`
	ThumbnailURL string `json:"thumbnail_url,omitempty"`
	Language string `json:"language,omitempty"`
	Published time.Time `json:"published,omitempty"`
	CollectedAt time.Time `json:"collected_at"`
}
type RefreshProgress struct {
	Running bool `json:"running"`
	Total int `json:"total"`
	Completed int `json:"completed"`
	Succeeded int `json:"succeeded"`
	Failed int `json:"failed"`
	NewArticles int `json:"new_articles"`
	CurrentSource string `json:"current_source,omitempty"`
	StartedAt time.Time `json:"started_at,omitempty"`
	UpdatedAt time.Time `json:"updated_at,omitempty"`
}

type State struct {
	db *sql.DB
	mu sync.RWMutex
	collectMu sync.Mutex
	refreshMu sync.Mutex
	refreshRunning bool
	progressMu sync.RWMutex
	progress RefreshProgress
	sources map[string]Source
	articles map[string]Article
	dataDir string
	client *http.Client
	pageMu sync.Mutex
	pageSeen map[string]bool
	robots map[string]robotsPolicy
	hostNext map[string]time.Time
	queue *PersistentQueue
	validateURL func(*url.URL) error // injectable URL policy for deterministic integration tests
}

type rss struct {
	Items []struct {
		Title string `xml:"title"`
		Link string `xml:"link"`
		GUID string `xml:"guid"`
		Description string `xml:"description"`
		Author string `xml:"author"`
		Creator string `xml:"creator"`
		PubDate string `xml:"pubDate"`
	} `xml:"channel>item"`
}
type atom struct {
	Entries []struct {
		Title string `xml:"title"`
		ID string `xml:"id"`
		Summary string `xml:"summary"`
		Author struct { Name string `xml:"name"` } `xml:"author"`
		Published string `xml:"published"`
		Updated string `xml:"updated"`
		Links []struct { Href string `xml:"href,attr"`; Rel string `xml:"rel,attr"` } `xml:"link"`
		MediaGroup struct { Thumbnail struct { URL string `xml:"url,attr"` } `xml:"thumbnail"` } `xml:"group"`
	} `xml:"entry"`
}

func main() {
	dir := env("ATLAS_DATA_DIR", "./data")
	if err := os.MkdirAll(dir, 0750); err != nil { log.Fatal(err) }
	db, err := openArticleDB(dir)
	if err != nil { log.Fatalf("open article database: %v", err) }
	defer db.Close()
	if err := importLegacyArticles(db, filepath.Join(dir, "articles.jsonl")); err != nil { log.Fatalf("import legacy articles: %v", err) }
	queue, err := openPersistentQueue(filepath.Join(dir, "crawler-queue.jsonl"))
	if err != nil { log.Fatalf("open crawler queue: %v", err) }
	defer queue.Close()
	s := &State{db: db, sources: map[string]Source{}, articles: map[string]Article{}, dataDir: dir, pageSeen: map[string]bool{}, robots: map[string]robotsPolicy{}, hostNext: map[string]time.Time{}, queue: queue}
	dialer := &net.Dialer{Timeout: duration("ATLAS_DIAL_TIMEOUT", 10*time.Second), KeepAlive: 30*time.Second}
	s.client = &http.Client{
		Timeout: duration("ATLAS_HTTP_TIMEOUT", 20*time.Second),
		Transport: &http.Transport{Proxy: nil, DialContext: safeDialContext(dialer), MaxIdleConns: 200, MaxIdleConnsPerHost: 10, MaxConnsPerHost: 100},
		CheckRedirect: func(req *http.Request, via []*http.Request) error {
			if len(via) >= 5 { return errors.New("redirect limit") }
			return validatePublicURL(req.URL)
		},
	}
	if err := s.load(); err != nil { log.Printf("load state: %v", err) }
	s.loadSeeds("/app/seeds.json")
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) { writeJSON(w, map[string]string{"status":"ok"}) })
	mux.HandleFunc("GET /api/v1/status", s.status)
	mux.HandleFunc("GET /api/v1/articles", s.listArticles)
	mux.HandleFunc("POST /api/v1/refresh", s.triggerRefresh)
	mux.HandleFunc("GET /api/v1/refresh/progress", s.refreshProgress)
	mux.HandleFunc("GET /api/v1/sources", s.listSources)
	server := &http.Server{Addr: env("ATLAS_LISTEN_ADDR", ":8080"), Handler: mux, ReadHeaderTimeout: 5*time.Second}
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	runnerDone := make(chan struct{})
	go func() { defer close(runnerDone); s.run(ctx) }()
	serverErr := make(chan error, 1)
	go func() { serverErr <- server.ListenAndServe() }()
	log.Printf("ATLAS cloud service listening on %s", server.Addr)
	select {
	case err := <-serverErr:
		if err != nil && !errors.Is(err, http.ErrServerClosed) { log.Printf("HTTP server: %v", err) }
		stop()
	case <-ctx.Done():
		shutdownCtx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		if err := server.Shutdown(shutdownCtx); err != nil {
			log.Printf("graceful shutdown: %v", err)
			_ = server.Close()
		}
		cancel()
		if err := <-serverErr; err != nil && !errors.Is(err, http.ErrServerClosed) { log.Printf("HTTP server: %v", err) }
	}
	<-runnerDone
}
func env(k, fallback string) string { if v:=os.Getenv(k); v!="" { return v }; return fallback }
func duration(k string, fallback time.Duration) time.Duration { if v:=os.Getenv(k); v!="" { if d,e:=time.ParseDuration(v); e==nil { return d } }; return fallback }
func writeJSON(w http.ResponseWriter, v any) { w.Header().Set("Content-Type","application/json"); _=json.NewEncoder(w).Encode(v) }
func (s *State) load() error {
	for name, target := range map[string]any{"sources.jsonl": &s.sources, "articles.jsonl": &s.articles} {
		if name == "articles.jsonl" && s.db != nil { continue }
		f, err := os.Open(filepath.Join(s.dataDir, name))
		if errors.Is(err, os.ErrNotExist) { continue }
		if err != nil { return err }
		scanner := bufio.NewScanner(f)
		scanner.Buffer(make([]byte, 64*1024), 16<<20)
		line := 0
		for scanner.Scan() {
			line++
			raw := scanner.Bytes()
			switch m := target.(type) {
			case *map[string]Source:
				var x Source
				if err := json.Unmarshal(raw, &x); err != nil {
					log.Printf("skip malformed %s record at line %d: %v", name, line, err)
					continue
				}
				// Older records did not contain enabled; default those to enabled,
				// while preserving an explicit false value from newer records.
				var fields map[string]json.RawMessage
				if err := json.Unmarshal(raw, &fields); err == nil {
					if _, exists := fields["enabled"]; !exists { x.Enabled = true }
				}
				(*m)[x.URL] = x
			case *map[string]Article:
				var x Article
				if err := json.Unmarshal(raw, &x); err != nil {
					log.Printf("skip malformed %s record at line %d: %v", name, line, err)
					continue
				}
				(*m)[x.ID] = x
			}
		}
		scanErr := scanner.Err()
		closeErr := f.Close()
		if scanErr != nil { return fmt.Errorf("read %s: %w", name, scanErr) }
		if closeErr != nil { return closeErr }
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
	u,e:=url.Parse(raw); if e!=nil || (u.Scheme!="https" && u.Scheme!="http") {return}; if s.validateURL!=nil { if s.validateURL(u)!=nil {return} } else if validatePublicURL(u)!=nil {return }
	u.Fragment=""; key:=u.String()
	s.mu.Lock(); defer s.mu.Unlock()
	if _,ok:=s.sources[key]; ok{return}
	adapter, platform, kind := sourceAdapterForURL(key); x:=Source{URL:key,Category:category,Adapter:adapter,Platform:platform,ResourceType:kind,DiscoveredAt:time.Now().UTC(),Enabled:true}; s.sources[key]=x; s.persist("sources.jsonl",x)
}
func isPublicIP(ip net.IP) bool {
	return ip != nil && ip.IsGlobalUnicast() && !ip.IsPrivate() && !ip.IsLoopback() &&
		!ip.IsLinkLocalUnicast() && !ip.IsLinkLocalMulticast() && !ip.IsMulticast() && !ip.IsUnspecified()
}

// Resolve once and dial the validated IP directly to prevent DNS rebinding.
func safeDialContext(dialer *net.Dialer) func(context.Context, string, string) (net.Conn, error) {
	return func(ctx context.Context, network, address string) (net.Conn, error) {
		host, port, err := net.SplitHostPort(address)
		if err != nil { return nil, err }
		var ips []net.IP
		if literal := net.ParseIP(strings.Trim(host, "[]")); literal != nil {
			ips = []net.IP{literal}
		} else {
			resolved, lookupErr := net.DefaultResolver.LookupIPAddr(ctx, host)
			if lookupErr != nil { return nil, lookupErr }
			for _, item := range resolved { ips = append(ips, item.IP) }
		}
		if len(ips) == 0 { return nil, errors.New("host resolved to no addresses") }
		for _, ip := range ips {
			if !isPublicIP(ip) { return nil, errors.New("non-public address blocked") }
		}
		var lastErr error
		for _, ip := range ips {
			conn, dialErr := dialer.DialContext(ctx, network, net.JoinHostPort(ip.String(), port))
			if dialErr == nil { return conn, nil }
			lastErr = dialErr
		}
		return nil, lastErr
	}
}

func validatePublicURL(u *url.URL) error {
	if u == nil || (u.Scheme != "https" && u.Scheme != "http") || u.Hostname() == "" {
		return errors.New("only http(s) URLs are allowed")
	}
	host := strings.ToLower(u.Hostname())
	if host == "localhost" || strings.HasSuffix(host, ".local") { return errors.New("local host blocked") }
	ips, err := net.LookupIP(host)
	if err != nil { return err }
	if len(ips) == 0 { return errors.New("host resolved to no addresses") }
	for _, ip := range ips {
		if !isPublicIP(ip) { return errors.New("non-public address blocked") }
	}
	return nil
}
func (s *State) fetchRaw(ctx context.Context, raw string) ([]byte,string,error) {
	body, contentType, _, _, err := s.fetchRawWithHeaders(ctx, raw, nil)
	return body, contentType, err
}

func (s *State) fetchRawWithHeaders(ctx context.Context, raw string, headers http.Header) ([]byte,string,http.Header,int,error) {
	u,e:=url.Parse(raw); if e!=nil{return nil,"",nil,0,e}
	if s.validateURL != nil { e=s.validateURL(u) } else { e=validatePublicURL(u) }
	if e!=nil{return nil,"",nil,0,e}
	req,e:=http.NewRequestWithContext(ctx,http.MethodGet,raw,nil); if e!=nil{return nil,"",nil,0,e}
	req.Header.Set("User-Agent","ATLAS-OSINT/0.1 (+public-information research; respect robots.txt)")
	for key, values := range headers { for _, value := range values { req.Header.Add(key,value) } }
	resp,e:=s.client.Do(req); if e!=nil{return nil,"",nil,0,e}; defer resp.Body.Close()
	responseHeaders:=resp.Header.Clone()
	if resp.StatusCode==http.StatusNotModified { return nil,resp.Header.Get("Content-Type"),responseHeaders,resp.StatusCode,nil }
	if resp.StatusCode<200 || resp.StatusCode>=300{return nil,resp.Header.Get("Content-Type"),responseHeaders,resp.StatusCode,fmt.Errorf("HTTP %d",resp.StatusCode)}
	b,e:=io.ReadAll(io.LimitReader(resp.Body,4<<20))
	return b,resp.Header.Get("Content-Type"),responseHeaders,resp.StatusCode,e
}

func (s *State) fetchWithPolicy(ctx context.Context, raw string, headers http.Header) ([]byte,string,http.Header,int,error) {
	u,err:=url.Parse(raw); if err!=nil{return nil,"",nil,0,err}
	policy,err:=s.robotsFor(ctx,u); if err!=nil{return nil,"",nil,0,err}
	if err=s.waitHost(ctx,u,policy.delay); err!=nil{return nil,"",nil,0,err}
	path:=u.EscapedPath(); if path=="" {path="/"}; if u.RawQuery!="" {path+="?"+u.RawQuery}
	if !policyAllowed(policy,path) {return nil,"",nil,0,fmt.Errorf("blocked by robots.txt: %s",u.Host)}
	return s.fetchRawWithHeaders(ctx,raw,headers)
}
func (s *State) fetchSource(ctx context.Context, src Source) ([]byte,string,http.Header,int,error) {
	headers:=make(http.Header)
	if src.ETag!="" { headers.Set("If-None-Match",src.ETag) }
	if src.LastModified!="" { headers.Set("If-Modified-Since",src.LastModified) }
	return s.fetchWithPolicy(ctx,src.URL,headers)
}
func (s *State) run(ctx context.Context) {
	s.discover(ctx); s.crawlPages(ctx); s.collect(ctx)
	d:=duration("ATLAS_DISCOVERY_INTERVAL",12*time.Hour); c:=duration("ATLAS_COLLECTION_INTERVAL",15*time.Minute)
	dt,ct:=time.NewTicker(d),time.NewTicker(c); defer dt.Stop(); defer ct.Stop()
	for { select { case <-ctx.Done():return; case <-dt.C:s.discover(ctx); s.crawlPages(ctx); case <-ct.C:s.crawlPages(ctx); s.collect(ctx) } }
}
func (s *State) snapshot() []Source { s.mu.RLock(); defer s.mu.RUnlock(); out:=make([]Source,0,len(s.sources)); for _,v:=range s.sources{out=append(out,v)}; return out }
func (s *State) discover(ctx context.Context) {
	for _,src:=range s.snapshot() {
		body,_,e:=s.fetch(ctx,src.URL); if e!=nil {log.Printf("discovery %s: %v",src.URL,e);continue}
		base,_:=url.Parse(src.URL)
		for _,candidate:=range discoverLinks(body,base) { s.addSource(candidate,src.Category) }
		for _,candidate:=range discoverCatalogResources(body,src.URL) { s.addSource(candidate,src.Category) }
	}
	log.Printf("discovery complete: %d sources",len(s.snapshot()))
}

func discoverCatalogResources(body []byte, source string) []string {
	root,ok:=platformObject(body); if !ok {return nil}
	result:=mapValue(root["result"]); datasets:=arrayValue(result["results"])
	found:=map[string]bool{}
	for _,raw:=range datasets {
		dataset:=mapValue(raw)
		for _,resource:=range arrayValue(dataset["resources"]) {
			u:=nestedText(mapValue(resource),"url")
			if resolved:=resolveFeedURL(source,u); resolved!="" { found[resolved]=true }
		}
	}
	out:=make([]string,0,len(found)); for u:=range found {out=append(out,u)}; sort.Strings(out); return out
}

func discoverLinks(body []byte, base *url.URL) []string {
	tagRE := regexp.MustCompile(`(?is)<link\b[^>]*>`)
	attrRE := regexp.MustCompile(`(?is)([a-zA-Z_:][-a-zA-Z0-9_:]*)\s*=\s*["']([^"']*)["']`)
	found := map[string]bool{}
	for _, tag := range tagRE.FindAll(body, 500) {
		attrs := map[string]string{}
		for _, match := range attrRE.FindAllSubmatch(tag, 20) {
			attrs[strings.ToLower(string(match[1]))] = strings.TrimSpace(string(match[2]))
		}
		rel, typ, href := strings.ToLower(attrs["rel"]), strings.ToLower(attrs["type"]), attrs["href"]
		accepted := strings.Contains(typ, "rss+xml") || strings.Contains(typ, "atom+xml") ||
			strings.Contains(typ, "feed+json") || strings.Contains(typ, "activity+json") ||
			strings.Contains(typ, "geo+json") || strings.Contains(typ, "text/csv") ||
			strings.Contains(typ, "text/calendar") || (rel == "api" && strings.Contains(typ, "json"))
		if !accepted || href == "" { continue }
		if u, err := base.Parse(href); err == nil && (u.Scheme == "https" || u.Scheme == "http") && u.Host != "" {
			u.Fragment = ""; found[u.String()] = true
		}
	}
	out := make([]string, 0, len(found))
	for v := range found { out = append(out, v) }
	sort.Strings(out)
	return out
}

func parseFeedTime(raw string) time.Time {
	raw = strings.TrimSpace(raw)
	if raw == "" { return time.Time{} }
	layouts := []string{time.RFC3339Nano, time.RFC3339, time.RFC1123Z, time.RFC1123, time.RFC822Z, time.RFC822, "2006-01-02", "Mon, 2 Jan 2006 15:04:05 -0700"}
	for _, layout := range layouts {
		if parsed, err := time.Parse(layout, raw); err == nil { return parsed.UTC() }
	}
	return time.Time{}
}

func resolveFeedURL(baseURL, raw string) string {
	if strings.TrimSpace(raw) == "" { return "" }
	base, err := url.Parse(baseURL)
	if err != nil { return "" }
	ref, err := url.Parse(strings.TrimSpace(raw))
	if err != nil { return "" }
	resolved := base.ResolveReference(ref)
	if (resolved.Scheme != "https" && resolved.Scheme != "http") || resolved.Host == "" { return "" }
	return resolved.String()
}

func (s *State) updateSource(src Source) {
	s.mu.Lock()
	s.sources[src.URL] = src
	s.persist("sources.jsonl",src)
	s.mu.Unlock()
}

func nextPageURL(headers http.Header, body []byte, current string) string {
	for _, part := range strings.Split(headers.Get("Link"), ",") {
		segments:=strings.Split(part,";")
		if len(segments)<2 || !strings.Contains(strings.ToLower(segments[1]),"rel=\"next\"") { continue }
		raw:=strings.Trim(strings.TrimSpace(segments[0]),"<> ")
		if next:=resolveFeedURL(current,raw); next!="" { return next }
	}
	var wb []json.RawMessage
	if json.Unmarshal(body,&wb)==nil && len(wb)>1 {
		var meta map[string]any
		if json.Unmarshal(wb[0],&meta)==nil {
			pages:=intNumber(meta["pages"]); page:=intNumber(meta["page"])
			if pages>page && page>0 { if u,err:=url.Parse(current); err==nil { q:=u.Query(); q.Set("page",strconv.Itoa(page+1)); u.RawQuery=q.Encode(); return u.String() } }
		}
	}
	var root map[string]any
	if json.Unmarshal(body,&root)==nil {
		for _,key:=range []string{"next","next_url","nextPage","next_page"} {
			if raw,ok:=root[key].(string); ok { if next:=resolveFeedURL(current,raw); next!="" { return next } }
		}
		if links,ok:=root["links"].(map[string]any); ok {
			if raw,ok:=links["next"].(string); ok { if next:=resolveFeedURL(current,raw); next!="" { return next } }
		}
		// Crossref and OpenAlex expose opaque cursor tokens in their metadata.
		if message,ok:=root["message"].(map[string]any); ok {
			if cursor,ok:=message["next-cursor"].(string); ok && cursor!="" { if u,err:=url.Parse(current); err==nil { q:=u.Query(); q.Set("cursor",cursor); u.RawQuery=q.Encode(); return u.String() } }
		}
		if meta,ok:=root["meta"].(map[string]any); ok {
			if cursor,ok:=meta["next_cursor"].(string); ok && cursor!="" { if u,err:=url.Parse(current); err==nil { q:=u.Query(); q.Set("cursor",cursor); u.RawQuery=q.Encode(); return u.String() } }
			total:=intNumber(meta["total"]); page:=intNumber(meta["page"]); perPage:=intNumber(meta["itemsPerPage"])
			if perPage==0 { perPage=intNumber(meta["per_page"]) }
			if total>0 && perPage>0 && page>0 && page*perPage<total { if u,err:=url.Parse(current); err==nil { q:=u.Query(); q.Set("page",strconv.Itoa(page+1)); u.RawQuery=q.Encode(); return u.String() } }
		}
		if cursor,ok:=root["cursor"].(string); ok && cursor!="" { if u,err:=url.Parse(current); err==nil { q:=u.Query(); q.Set("cursor",cursor); u.RawQuery=q.Encode(); return u.String() } }
		// PeerTube-style offset pagination.
		total:=intNumber(root["total"]); page:=intNumber(root["page"]); count:=intNumber(root["count"])
		if total>0 && page>0 && count>0 && page*count<total { if u,err:=url.Parse(current); err==nil { q:=u.Query(); q.Set("page",strconv.Itoa(page+1)); u.RawQuery=q.Encode(); return u.String() } }
		// Reddit-style cursor pagination: data.after is opaque and must be carried forward.
		if data,ok:=root["data"].(map[string]any); ok {
			if after,ok:=data["after"].(string); ok && after!="" {
				if u,err:=url.Parse(current); err==nil {
					q:=u.Query(); q.Set("after",after); if q.Get("limit")=="" { q.Set("limit","100") }; u.RawQuery=q.Encode()
					return u.String()
				}
			}
		}
	}
	return ""
}

func (s *State) collect(ctx context.Context) {
	s.collectWithForce(ctx, false)
}

func (s *State) collectWithForce(ctx context.Context, force bool) {
	s.collectMu.Lock()
	defer s.collectMu.Unlock()
	maxWorkers := 100
	if raw := os.Getenv("ATLAS_COLLECTION_CONCURRENCY"); raw != "" {
		if parsed, err := strconv.Atoi(raw); err == nil && parsed > 0 && parsed <= 100 {
			maxWorkers = parsed
		}
	}
	sem := make(chan struct{}, maxWorkers)
	var wg sync.WaitGroup
	selected := make([]Source, 0)
	for _, src := range s.snapshot() {
		if shouldCollectSource(src, force, time.Now()) {
			selected = append(selected, src)
		}
	}
	if force {
		s.progressMu.Lock()
		s.progress = RefreshProgress{Running:true, Total:len(selected), StartedAt:time.Now().UTC(), UpdatedAt:time.Now().UTC()}
		s.progressMu.Unlock()
	}
	for _, src := range selected {
		select {
		case sem <- struct{}{}:
		case <-ctx.Done():
			break
		}
		if ctx.Err() != nil {
			break
		}
		wg.Add(1)
		go func(src Source) {
			defer wg.Done()
			defer func() { <-sem }()
			if force {
				s.progressMu.Lock()
				s.progress.CurrentSource = src.URL
				s.progress.UpdatedAt = time.Now().UTC()
				s.progressMu.Unlock()
			}
			newCount, failed := s.collectSource(ctx, src)
			if force {
				s.progressMu.Lock()
				s.progress.Completed++
				s.progress.NewArticles += newCount
				if failed { s.progress.Failed++ } else { s.progress.Succeeded++ }
				s.progress.UpdatedAt = time.Now().UTC()
				s.progressMu.Unlock()
			}
		}(src)
	}
	wg.Wait()
	if force {
		s.progressMu.Lock()
		s.progress.Running = false
		s.progress.CurrentSource = ""
		s.progress.UpdatedAt = time.Now().UTC()
		s.progressMu.Unlock()
	}
	log.Printf("collection complete: %d articles", s.articleCount())
}

func shouldCollectSource(src Source, force bool, now time.Time) bool {
	return src.Enabled && (force || !src.NextFetchAt.After(now))
}

func (s *State) collectSource(ctx context.Context, src Source) (int, bool) {
	src.LastAttempt = time.Now().UTC()
	seenPages := map[string]bool{}
	pages, itemsAdded := 0, 0
	var firstETag, firstModified string
	firstStatus := 0
	var failure error
	pageURL := src.URL
	for pages < 10 && pageURL != "" && !seenPages[pageURL] {
		seenPages[pageURL] = true
		var body []byte
		var contentType string
		var headers http.Header
		var status int
		var err error
		if pages == 0 {
			body, contentType, headers, status, err = s.fetchSource(ctx, src)
		} else {
			body, contentType, headers, status, err = s.fetchWithPolicy(ctx, pageURL, nil)
		}
		if pages == 0 {
			firstETag = headers.Get("ETag")
			firstModified = headers.Get("Last-Modified")
			firstStatus = status
		}
		if err != nil {
			failure = err
			break
		}
		pages++
		nextURL := ""
		if status != http.StatusNotModified {
			for _, article := range parseWithConnectors(body, contentType, pageURL) {
				if article.Title == "" || article.URL == "" {
					continue
				}
				if article.ID == "" {
					article.ID = article.URL
				}
				inserted, storeErr := s.saveArticle(article)
				if storeErr != nil {
					log.Printf("store article %s: %v", article.URL, storeErr)
				} else if inserted {
					itemsAdded++
				}
			}
			nextURL = nextPageURL(headers, body, pageURL)
		}
		if pages == 1 {
			if src.BackfillComplete {
				pageURL = ""
			} else if src.BackfillURL != "" {
				pageURL = src.BackfillURL
			} else {
				src.BackfillURL = nextURL
				pageURL = nextURL
				if nextURL == "" {
					src.BackfillComplete = true
				}
			}
		} else {
			src.BackfillURL = nextURL
			if nextURL == "" {
				src.BackfillComplete = true
				pageURL = ""
			} else {
				pageURL = nextURL
			}
		}
		if status == http.StatusNotModified && pages == 1 && src.BackfillURL == "" {
			src.BackfillComplete = true
		}
	}
	src.LastChecked = time.Now().UTC()
	src.PagesFetched = pages
	src.ItemsFetched += itemsAdded
	src.HTTPStatus = firstStatus
	if failure != nil {
		src.FailureCount++
		src.LastError = failure.Error()
		backoff := time.Minute * time.Duration(1<<min(src.FailureCount, 8))
		if backoff > 6*time.Hour {
			backoff = 6 * time.Hour
		}
		src.NextFetchAt = time.Now().Add(backoff).UTC()
		log.Printf("collection %s failed (%d): %v", src.URL, src.FailureCount, failure)
	} else {
		src.LastSuccess = time.Now().UTC()
		src.LastError = ""
		src.FailureCount = 0
		src.NextFetchAt = time.Now().Add(duration("ATLAS_COLLECTION_INTERVAL", 15*time.Minute)).UTC()
		if firstETag != "" {
			src.ETag = firstETag
		}
		if firstModified != "" {
			src.LastModified = firstModified
		}
	}
	s.updateSource(src)
	return itemsAdded, failure != nil
}

func articleTime(article Article) time.Time {
	if !article.Published.IsZero() { return article.Published }
	return article.CollectedAt
}

func (s *State) articleSnapshot() []Article {
	if s.db != nil {
		page, err := listArticlePage(s.db, 200, "")
		if err != nil { log.Printf("read recent articles: %v", err); return nil }
		return page.Items
	}
	s.mu.RLock()
	defer s.mu.RUnlock()
	out := make([]Article, 0, len(s.articles))
	for _, article := range s.articles { out = append(out, article) }
	sort.Slice(out, func(i, j int) bool {
		left, right := articleTime(out[i]), articleTime(out[j])
		if left.Equal(right) { return out[i].CollectedAt.After(out[j].CollectedAt) }
		return left.After(right)
	})
	return out
}

func (s *State) articleCount() int64 {
	if s.db != nil {
		var count int64
		if err := s.db.QueryRow("SELECT value FROM app_meta WHERE key='article_count'").Scan(&count); err == nil { return count }
	}
	s.mu.RLock()
	defer s.mu.RUnlock()
	return int64(len(s.articles))
}

func (s *State) saveArticle(article Article) (bool, error) {
	if article.ID == "" { article.ID = article.URL }
	if s.db != nil { return insertArticleIfNew(s.db, article) }
	s.mu.Lock()
	defer s.mu.Unlock()
	if _, exists := s.articles[article.ID]; exists { return false, nil }
	s.articles[article.ID] = article
	s.persist("articles.jsonl", article)
	return true, nil
}

func (s *State) triggerRefresh(w http.ResponseWriter, r *http.Request) {
	s.refreshMu.Lock()
	if s.refreshRunning {
		s.refreshMu.Unlock()
		w.WriteHeader(http.StatusAccepted)
		writeJSON(w, map[string]any{"status":"already_running"})
		return
	}
	s.refreshRunning = true
	s.refreshMu.Unlock()
	s.progressMu.Lock()
	s.progress = RefreshProgress{Running:true, StartedAt:time.Now().UTC(), UpdatedAt:time.Now().UTC()}
	s.progressMu.Unlock()
	go func() {
		defer func() { s.refreshMu.Lock(); s.refreshRunning = false; s.refreshMu.Unlock() }()
		ctx, cancel := context.WithTimeout(context.Background(), 30*time.Minute)
		defer cancel()
		s.collectWithForce(ctx, true)
	}()
	w.WriteHeader(http.StatusAccepted)
	writeJSON(w, map[string]any{"status":"started"})
}

func (s *State) refreshProgress(w http.ResponseWriter, r *http.Request) {
	s.progressMu.RLock()
	p := s.progress
	s.progressMu.RUnlock()
	writeJSON(w, p)
}

func (s *State) status(w http.ResponseWriter, r *http.Request) {
	sources:=s.snapshot(); healthy,failed:=0,0
	for _,src:=range sources { if src.FailureCount>0 {failed++} else if !src.LastSuccess.IsZero() {healthy++} }
	s.refreshMu.Lock()
	refreshing := s.refreshRunning
	s.refreshMu.Unlock()
	writeJSON(w,map[string]any{"service":"ATLAS OSINT Cloud","status":"running","refresh_running":refreshing,"sources":len(sources),"healthy_sources":healthy,"failed_sources":failed,"articles":s.articleCount(),"last_checked":time.Now().UTC()})
}

func (s *State) listArticles(w http.ResponseWriter, r *http.Request) {
	limit,_:=strconv.Atoi(r.URL.Query().Get("limit"))
	if limit<=0 || limit>200 { limit=50 }
	if s.db != nil {
		page, err := listArticlePage(s.db, limit, r.URL.Query().Get("cursor"))
		if err != nil { http.Error(w, "invalid pagination cursor", http.StatusBadRequest); return }
		writeJSON(w,map[string]any{"items":page.Items,"count":len(page.Items),"total":page.Total,"has_more":page.HasMore,"next_cursor":page.NextCursor})
		return
	}
	all:=s.articleSnapshot()
	offset,_:=strconv.Atoi(r.URL.Query().Get("offset")); if offset<0 {offset=0}; if offset>len(all) {offset=len(all)}
	end:=offset+limit; if end>len(all) {end=len(all)}
	writeJSON(w,map[string]any{"items":all[offset:end],"count":end-offset,"total":len(all),"offset":offset,"limit":limit,"has_more":end<len(all),"next_offset":end})
}
func (s *State) listSources(w http.ResponseWriter,r *http.Request) {
	all:=s.snapshot()
	sort.Slice(all,func(i,j int)bool{return all[i].URL<all[j].URL})
	writeJSON(w,map[string]any{"items":all,"count":len(all)})
}
