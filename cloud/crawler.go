package main

import (
 "context"
 "encoding/xml"
 "encoding/json"
 "fmt"
 "html"
 "net/url"
 "regexp"
 "strings"
 "time"
)

type robotsRule struct { allow bool; path string }
type robotsPolicy struct { rules []robotsRule; delay time.Duration; sitemaps []string; denied bool }
type jsonFeed struct { Items []struct { ID string `json:"id"`; URL string `json:"url"`; ExternalURL string `json:"external_url"`; Title string `json:"title"`; Summary string `json:"summary"`; ContentText string `json:"content_text"`; ContentHTML string `json:"content_html"`; DatePublished string `json:"date_published"`; DateModified string `json:"date_modified"`; Authors []struct { Name string `json:"name"` } `json:"authors"` } `json:"items"` }
type sitemapIndex struct { Locations []string `xml:"sitemap>loc"`; URLs []string `xml:"url>loc"` }
type pageTask struct { url string; depth int }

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
 const maxPages=300
 const maxDepth=2
 queue:=[]pageTask{}
 queued:=map[string]bool{}
 add:=func(raw string,depth int) {
  if len(queue)>=maxPages || depth>maxDepth{return}
  u,e:=url.Parse(raw); if e!=nil || (u.Scheme!="http" && u.Scheme!="https") || u.Host=="" {return}
  u.Fragment=""
  key:=u.String()
  s.pageMu.Lock(); seen:=s.pageSeen[key]; if !seen && len(s.pageSeen)<20000 {s.pageSeen[key]=true} else if !seen {seen=true}; s.pageMu.Unlock()
  if !seen && !queued[key] {queued[key]=true;queue=append(queue,pageTask{key,depth})}
 }
 roots:=s.snapshot()
 for _,src:=range roots {
  u,e:=url.Parse(src.URL); if e!=nil{continue}
  policy,e:=s.robotsFor(ctx,u); if e==nil {for _,sm:=range policy.sitemaps {add(sm,0)}}
  sm:=*u; sm.Path="/sitemap.xml"; sm.RawQuery=""; sm.Fragment=""; add(sm.String(),0)
 }
 processed:=0
 for len(queue)>0 && processed<maxPages {
  if ctx.Err()!=nil{return}
  task:=queue[0];queue=queue[1:];processed++
  body,ctype,err:=s.fetch(ctx,task.url); if err!=nil{continue}
  if strings.Contains(strings.ToLower(ctype),"xml") || strings.HasSuffix(strings.ToLower(task.url),".xml") {
   var sm sitemapIndex
   if xml.Unmarshal(body,&sm)==nil {
    for _,v:=range sm.Locations {add(v,task.depth+1)}
    for _,v:=range sm.URLs {add(v,task.depth+1)}
   }
   continue
  }
  if !strings.Contains(strings.ToLower(ctype),"html") && !strings.Contains(strings.ToLower(ctype),"xhtml") {continue}
  title,summary,text:=extractPage(string(body))
  if title=="" || len(text)<160 {continue}
  u,_:=url.Parse(task.url)
  article:=Article{ID:task.url,Title:title,Summary:summary,Body:text,URL:task.url,Source:u.Scheme+"://"+u.Host,CollectedAt:time.Now().UTC()}
  s.mu.Lock()
  if _,exists:=s.articles[article.ID]; !exists {s.articles[article.ID]=article;s.persist("articles.jsonl",article)}
  s.mu.Unlock()
  if task.depth<maxDepth {
   for _,link:=range extractPageLinks(string(body),u) {add(link,task.depth+1)}
  }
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
  if u.Host!=base.Host || (u.Scheme!="http" && u.Scheme!="https"){continue}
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
