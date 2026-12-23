package main

import (
 "context"
 "encoding/xml"
 "encoding/json"
 "fmt"
 "html"
 "log"
 "net/url"
 "regexp"
 "strings"
 "time"
)

type robotsRule struct { allow bool; path string }
type robotsPolicy struct { rules []robotsRule; delay time.Duration; sitemaps []string; denied bool }
type jsonFeed struct { Items []struct { ID string `json:"id"`; URL string `json:"url"`; ExternalURL string `json:"external_url"`; Title string `json:"title"`; Summary string `json:"summary"`; ContentText string `json:"content_text"`; ContentHTML string `json:"content_html"`; DatePublished string `json:"date_published"`; DateModified string `json:"date_modified"`; Authors []struct { Name string `json:"name"` } `json:"authors"` } `json:"items"` }
type sitemapIndex struct { Locations []string `xml:"sitemap>loc"`; URLs []string `xml:"url>loc"` }

var (
 tagRE = regexp.MustCompile(`(?s)<[^>]*>`)
 spaceRE = regexp.MustCompile(`\s+`)
 titleRE = regexp.MustCompile(`(?is)<title[^>]*>(.*?)</title>`)
 descRE = regexp.MustCompile(`(?is)<meta[^>]+name=["']description["'][^>]+content=["']([^"']*)["']`)
 skipRE = regexp.MustCompile(`(?is)<(script|style|noscript|svg)[^>]*>.*?</(script|style|noscript|svg)>`)
)

func (s *State) fetch(ctx context.Context, raw string) ([]byte,string,error) {
 u,err:=url.Parse(raw); if err!=nil{return nil,"",err}
 policy,err:=s.robotsFor(ctx,u); if err!=nil{return nil,"",err}
 if err=s.waitHost(ctx,u,policy.delay); err!=nil{return nil,"",err}
 path:=u.EscapedPath(); if path=="" {path="/"}; if u.RawQuery!="" {path+="?"+u.RawQuery}
 if !policyAllowed(policy,path) {return nil,"",fmt.Errorf("blocked by robots.txt: %s",u.Host)}
 return s.fetchRaw(ctx,raw)
}

func (s *State) waitHost(ctx context.Context,u *url.URL,delay time.Duration) error {
	if s.queue != nil { return s.queue.ReserveHost(ctx, strings.ToLower(u.Host), delay) }
	host:=strings.ToLower(u.Host)
	s.pageMu.Lock(); next:=s.hostNext[host]; now:=time.Now(); wait:=time.Duration(0)
	if next.After(now) {wait=next.Sub(now)}
	if delay<time.Second {delay=time.Second}; s.hostNext[host]=now.Add(wait+delay)
	s.pageMu.Unlock()
	if wait<=0{return nil}
	timer:=time.NewTimer(wait); defer timer.Stop()
	select {case <-ctx.Done():return ctx.Err();case <-timer.C:return nil}
}

func (s *State) robotsFor(ctx context.Context,u *url.URL) (robotsPolicy,error) {
 host:=strings.ToLower(u.Scheme+"://"+u.Host)
 s.pageMu.Lock(); cached,ok:=s.robots[host]; s.pageMu.Unlock()
 if ok{return cached,nil}
 policy:=robotsPolicy{}
 robotsURL:=*u; robotsURL.Path="/robots.txt"; robotsURL.RawQuery=""; robotsURL.Fragment=""
 body,_,err:=s.fetchRaw(ctx,robotsURL.String())
 if err!=nil {
  // A missing/unavailable robots file is treated conservatively for server errors,
  // while ordinary 404/410 is handled as no published policy.
  if strings.Contains(err.Error(),"HTTP 404") || strings.Contains(err.Error(),"HTTP 410") { }
  if ctx.Err()!=nil{return policy,ctx.Err()}
  if strings.Contains(err.Error(),"HTTP 5") || strings.Contains(err.Error(),"timeout") {policy.denied=true}
 } else {policy=parseRobots(string(body))}
 s.pageMu.Lock(); s.robots[host]=policy; s.pageMu.Unlock()
 return policy,nil
}

func parseRobots(raw string) robotsPolicy {
 var p robotsPolicy
 agents:=[]string{}
 groupRules:=[]robotsRule{}
 groupHasRules:=false
 flush:=func(){
  selected:=false
  for _,agent:=range agents {if agent=="*" {selected=true;break}}
  if selected {p.rules=append(p.rules,groupRules...)}
  agents=nil;groupRules=nil;groupHasRules=false
 }
 for _,line:=range strings.Split(raw,"\n") {
  line=strings.TrimSpace(strings.SplitN(line,"#",2)[0]); if line==""{continue}
  parts:=strings.SplitN(line,":",2); if len(parts)!=2{continue}
  key,val:=strings.ToLower(strings.TrimSpace(parts[0])),strings.TrimSpace(parts[1])
  switch key {
  case "user-agent":
   if groupHasRules {flush()}
   agents=append(agents,strings.ToLower(val))
  case "allow","disallow":
   groupHasRules=true
   if val!="" {groupRules=append(groupRules,robotsRule{allow:key=="allow",path:val})}
  case "crawl-delay":
   if seconds,e:=time.ParseDuration(val+"s");e==nil && seconds>p.delay {p.delay=seconds}
  case "sitemap":
   if val!="" {p.sitemaps=append(p.sitemaps,val)}
  }
 }
 if len(agents)>0 {flush()}
 return p
}

func policyAllowed(p robotsPolicy,path string) bool {
 if p.denied{return false}
 best:=-1; allowed:=true
 for _,r:=range p.rules {
  pattern:=strings.TrimSuffix(r.path,"$")
  if strings.HasPrefix(path,pattern) && len(pattern)>=best {best=len(pattern);allowed=r.allow}
 }
 return allowed
}

func (s *State) crawlPages(ctx context.Context) {
	const maxPages = 300
	const maxDepth = 2
	if s.queue == nil { log.Printf("crawler queue unavailable; skipping page crawl"); return }
	add := func(raw string, depth int) {
		if depth > maxDepth { return }
		u, err := url.Parse(strings.TrimSpace(raw))
		if err != nil || (u.Scheme != "http" && u.Scheme != "https") || u.Host == "" { return }
		u.Fragment = ""
		if _, err := s.queue.Enqueue(u.String(), depth); err != nil { log.Printf("queue page %s: %v", u, err) }
	}
	for _, src := range s.snapshot() {
		u, err := url.Parse(src.URL); if err != nil { continue }
		policy, err := s.robotsFor(ctx, u)
		if err == nil { for _, sm := range policy.sitemaps { add(sm, 0) } }
		sm := *u; sm.Path = "/sitemap.xml"; sm.RawQuery = ""; sm.Fragment = ""; add(sm.String(), 0)
	}
	processed := 0
	for processed < maxPages {
		if ctx.Err() != nil { return }
		task, ok, err := s.queue.Claim(time.Now().UTC())
		if err != nil { log.Printf("claim crawler task: %v", err); return }
		if !ok { return }
		processed++
		body, ctype, err := s.fetch(ctx, task.URL)
		if err != nil {
			if retryErr := s.queue.Retry(task.URL, err.Error(), time.Now().UTC()); retryErr != nil { log.Printf("retry crawler task %s: %v", task.URL, retryErr) }
			continue
		}
		lowerType := strings.ToLower(ctype)
		if strings.Contains(lowerType, "xml") || strings.HasSuffix(strings.ToLower(task.URL), ".xml") {
			var sm sitemapIndex
			if xml.Unmarshal(body, &sm) == nil {
				for _, v := range sm.Locations { add(v, task.Depth+1) }
				for _, v := range sm.URLs { add(v, task.Depth+1) }
			}
			if err := s.queue.Complete(task.URL, time.Now().UTC()); err != nil { log.Printf("complete crawler task %s: %v", task.URL, err) }
			continue
		}
		if strings.Contains(lowerType, "html") || strings.Contains(lowerType, "xhtml") {
			title, summary, text := extractPage(string(body))
			mediaURL, thumbnailURL, language := extractMediaMetadata(body, task.URL)
			if title != "" && (len(text) >= 160 || mediaURL != "" || thumbnailURL != "") {
				u, _ := url.Parse(task.URL)
				resourceType := "article"
				if mediaURL != "" || thumbnailURL != "" { resourceType = "media" }
				article := Article{ID: task.URL, Title: title, Summary: summary, Body: text, URL: task.URL, Source: u.Scheme + "://" + u.Host, ResourceType: resourceType, MediaURL: mediaURL, ThumbnailURL: thumbnailURL, Language: language, CollectedAt: time.Now().UTC()}
				s.mu.Lock()
				if _, exists := s.articles[article.ID]; !exists { s.articles[article.ID] = article; s.persist("articles.jsonl", article) }
				s.mu.Unlock()
			}
			if task.Depth < maxDepth {
				u, _ := url.Parse(task.URL)
				for _, link := range extractPageLinks(string(body), u) { add(link, task.Depth+1) }
			}
		}
		if err := s.queue.Complete(task.URL, time.Now().UTC()); err != nil { log.Printf("complete crawler task %s: %v", task.URL, err) }
	}
}

func extractPage(raw string)(string,string,string) {
 title:=""
 if m:=titleRE.FindStringSubmatch(raw);len(m)>1 {title=strings.TrimSpace(html.UnescapeString(tagRE.ReplaceAllString(m[1]," ")))}
 summary:=""
 if m:=descRE.FindStringSubmatch(raw);len(m)>1 {summary=strings.TrimSpace(html.UnescapeString(m[1]))}
 cleaned:=skipRE.ReplaceAllString(raw," ")
 text:=html.UnescapeString(tagRE.ReplaceAllString(cleaned," "))
 text=spaceRE.ReplaceAllString(text," ")
 return title,summary,strings.TrimSpace(text)
}
func extractPageLinks(raw string,base *url.URL) []string {
 re:=regexp.MustCompile(`(?is)href\s*=\s*["']([^"'#]+)["']`)
 found:=map[string]bool{}
 for _,m:=range re.FindAllStringSubmatch(raw,500) {
  ref,e:=url.Parse(strings.TrimSpace(m[1]));if e!=nil{continue}
  u:=base.ResolveReference(ref)
  if (u.Host!=base.Host && !isPublicMediaHost(u.Hostname())) || (u.Scheme!="http" && u.Scheme!="https"){continue}
  u.Fragment=""; found[u.String()]=true
 }
 out:=make([]string,0,len(found));for v:=range found{out=append(out,v)}
 return out
}


func parseJSONFeed(body []byte, source string) []Article {
 var feed jsonFeed
 if err:=json.Unmarshal(body,&feed); err!=nil {return nil}
 out:=make([]Article,0,len(feed.Items))
 for _,item:=range feed.Items {
  link:=item.URL; if link=="" {link=item.ExternalURL}; if link=="" {link=item.ID}
  link=resolveFeedURL(source,link); if link=="" || strings.TrimSpace(item.Title)=="" {continue}
  published:=parseFeedTime(item.DatePublished); if published.IsZero(){published=parseFeedTime(item.DateModified)}
  author:="";if len(item.Authors)>0 {author=item.Authors[0].Name}
  bodyText:=strings.TrimSpace(item.ContentText)
  if bodyText=="" && item.ContentHTML!="" {_,_,bodyText=extractPage(item.ContentHTML)}
  summary:=strings.TrimSpace(item.Summary);if summary=="" && bodyText!="" {summary=bodyText;if len(summary)>500 {summary=summary[:500]}}
  out=append(out,Article{ID:link,Title:strings.TrimSpace(item.Title),Summary:summary,Body:bodyText,Author:author,URL:link,Source:source,Published:published,CollectedAt:time.Now().UTC()})
 }
 return out
}

func isPublicMediaHost(host string) bool {
	host = strings.ToLower(strings.TrimSuffix(host, "."))
	for _, domain := range []string{"youtube.com","youtu.be","youtube-nocookie.com","vimeo.com","dailymotion.com"} {
		if host == domain || strings.HasSuffix(host, "."+domain) { return true }
	}
	return false
}
