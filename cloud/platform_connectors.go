package main

import (
	"encoding/json"
	"net/url"
	"strconv"
	"regexp"
	"strings"
	"time"
)

// platformConnector adapts well-known public API response shapes into the common timeline model.
// It never authenticates, circumvents access controls, or requests private account data.
type platformConnector struct {
	name string
	match func(*url.URL) bool
	parse func([]byte, string) []Article
}

func (c platformConnector) Name() string { return c.name }
func (c platformConnector) Match(contentType, source string, body []byte) bool {
	u, err := url.Parse(source)
	return err == nil && c.match(u)
}
func (c platformConnector) Parse(body []byte, source string) []Article { return c.parse(body, source) }

func platformObject(body []byte) (map[string]any, bool) {
	var v map[string]any
	if json.Unmarshal(body, &v) != nil { return nil, false }
	return v, true
}
func mapValue(v any) map[string]any { m, _ := v.(map[string]any); return m }
func arrayValue(v any) []any { a, _ := v.([]any); return a }
func textValue(v any) string {
	switch x := v.(type) {
	case string: return strings.TrimSpace(x)
	case float64: return strconv.FormatFloat(x, 'f', -1, 64)
	case json.Number: return x.String()
	case []any:
		for _, item := range x { if s := textValue(item); s != "" { return s } }
	case map[string]any:
		for _, key := range []string{"display_name", "name", "value", "url"} { if s := textValue(x[key]); s != "" { return s } }
	}
	return ""
}
func nestedText(m map[string]any, keys ...string) string {
	for _, key := range keys { if s := textValue(m[key]); s != "" { return s } }
	return ""
}
func htmlToText(s string) string {
	s = regexp.MustCompile(`(?is)<(script|style)[^>]*>.*?</(script|style)>`).ReplaceAllString(s, " ")
	s = regexp.MustCompile(`(?s)<[^>]*>`).ReplaceAllString(s, " ")
	return strings.TrimSpace(strings.Join(strings.Fields(s), " "))
}
func newPlatformArticle(source, platform, kind, title, link, summary, author string, published time.Time) Article {
	if link == "" { link = source } else { link = resolveFeedURL(source, link) }
	return Article{ID: link, Title: strings.TrimSpace(title), URL: link, Source: source, Platform: platform, ResourceType: kind, Summary: strings.TrimSpace(summary), Author: strings.TrimSpace(author), Published: published, CollectedAt: time.Now().UTC()}
}


func redditConnector() SourceConnector {
	return platformConnector{name:"reddit-public-json",match:func(u *url.URL)bool{return (u.Hostname()=="www.reddit.com" || u.Hostname()=="reddit.com") && strings.HasSuffix(strings.ToLower(u.Path),".json")},parse:func(body []byte,source string)[]Article{
		root,ok:=platformObject(body); if !ok{return nil}; data:=mapValue(root["data"]); rows:=arrayValue(data["children"]); out:=[]Article{}
		for _,raw:=range rows { post:=mapValue(mapValue(raw)["data"]); title:=nestedText(post,"title"); permalink:=nestedText(post,"permalink"); if title=="" || permalink=="" {continue}
			link:=resolveFeedURL("https://www.reddit.com",permalink); summary:=nestedText(post,"selftext"); if summary=="" {summary=nestedText(post,"url_overridden_by_dest","url")}
			author:=nestedText(post,"author"); published:=time.Time{}; if n,ok:=post["created_utc"].(float64);ok && n>0 {published=time.Unix(int64(n),0).UTC()}
			a:=newPlatformArticle(source,"reddit","social-post",title,link,summary,author,published)
			a.ThumbnailURL=nestedText(post,"thumbnail"); if strings.HasPrefix(a.ThumbnailURL,"http") {a.MediaURL=a.ThumbnailURL; a.ResourceType="social-media"}
			out=append(out,a)
		}; return out
	}}
}

func peerTubeConnector() SourceConnector {
	return platformConnector{name:"peertube-public-api",match:func(u *url.URL)bool{return strings.Contains(strings.ToLower(u.Path),"/api/v1/videos")},parse:func(body []byte,source string)[]Article{
		root,ok:=platformObject(body); if !ok{return nil}; rows:=arrayValue(root["data"]); out:=[]Article{}
		for _,raw:=range rows { m:=mapValue(raw); title:=nestedText(m,"name","title"); link:=nestedText(m,"url"); if title=="" {continue}
			account:=mapValue(m["account"]); author:=nestedText(account,"displayName","name"); thumb:=nestedText(m,"thumbnailPath","thumbnailUrl"); thumb=resolveFeedURL(source,thumb)
			published:=parseFeedTime(nestedText(m,"publishedAt","createdAt")); a:=newPlatformArticle(source,"peertube","video",title,link,nestedText(m,"description"),author,published)
			a.MediaURL=nestedText(m,"streamingPlaylists"); if a.MediaURL=="" {a.MediaURL=link}; a.ThumbnailURL=thumb; a.ResourceType="video"; out=append(out,a)
		}; return out
	}}
}

func worldBankConnector() SourceConnector {
	return platformConnector{name:"world-bank-indicators",match:func(u *url.URL)bool{return u.Hostname()=="api.worldbank.org" && strings.Contains(strings.ToLower(u.Path),"/indicator/")},parse:func(body []byte,source string)[]Article{
		var rows []json.RawMessage; if json.Unmarshal(body,&rows)!=nil || len(rows)<2{return nil}; var records []map[string]any
		if json.Unmarshal(rows[1],&records)!=nil{return nil}; out:=[]Article{}
		for _,m:=range records { country:=nestedText(mapValue(m["country"]),"value"); indicator:=nestedText(mapValue(m["indicator"]),"value"); date:=nestedText(m,"date"); value:=textValue(m["value"]); if country=="" || indicator=="" || date=="" {continue}
			title:=indicator+" — "+country+" ("+date+")"; summary:="Value: "+value
			a:=newPlatformArticle(source,"world-bank","dataset-observation",title,source,summary,"World Bank",parseFeedTime(date)); a.ID=source+"|"+country+"|"+indicator+"|"+date; a.ResourceType="dataset-observation"; out=append(out,a)
		}; return out
	}}
}
\nfunc ckanConnector() SourceConnector {
	return platformConnector{name:"ckan-open-data-catalog", match:func(u *url.URL) bool { return strings.EqualFold(u.Hostname(),"catalog.data.gov") && strings.Contains(u.Path,"/api/3/action/package_search") }, parse:func(body []byte, source string) []Article {
		root,ok:=platformObject(body); if !ok { return nil }
		result:=mapValue(root["result"]); out:=[]Article{}
		for _,raw:=range arrayValue(result["results"]) {
			m:=mapValue(raw); title:=nestedText(m,"title","name"); if title=="" { continue }
			link:="https://catalog.data.gov/dataset/"+url.PathEscape(nestedText(m,"name"))
			resources:=arrayValue(m["resources"]); if len(resources)>0 { if resourceURL:=nestedText(mapValue(resources[0]),"url"); resourceURL!="" { link=resourceURL } }
			org:=mapValue(m["organization"]); author:=nestedText(org,"title","name")
			a:=newPlatformArticle(source,"data.gov","dataset",title,link,nestedText(m,"notes"),author,parseFeedTime(nestedText(m,"metadata_created")))
			a.ResourceType="dataset"; out=append(out,a)
		}
		return out
	}}
}

func crossrefConnector() SourceConnector {
	return platformConnector{name:"crossref-works", match:func(u *url.URL) bool { return strings.EqualFold(u.Hostname(),"api.crossref.org") && strings.HasPrefix(u.Path,"/works") }, parse:func(body []byte, source string) []Article {
		root,ok:=platformObject(body); if !ok { return nil }
		message:=mapValue(root["message"]); items:=arrayValue(message["items"]); out:=make([]Article,0,len(items))
		for _, raw:=range items {
			m:=mapValue(raw); title:=textValue(m["title"]); link:=nestedText(m,"URL"); if title=="" || link=="" { continue }
			author:=""; authors:=arrayValue(m["author"]); if len(authors)>0 { a:=mapValue(authors[0]); author=strings.TrimSpace(nestedText(a,"given")+" "+nestedText(a,"family")) }
			date:=time.Time{}; dateMap:=mapValue(m["published"]); if dateMap==nil { dateMap=mapValue(m["published-print"]) }; parts:=arrayValue(dateMap["date-parts"])
			if len(parts)>0 { p:=arrayValue(parts[0]); if len(p)>=1 { y:=intNumber(p[0]); month,day:=1,1; if len(p)>1 {month=intNumber(p[1])}; if len(p)>2 {day=intNumber(p[2])}; if y>0 {date=time.Date(y,time.Month(month),day,0,0,0,0,time.UTC)} } }
			a:=newPlatformArticle(source,"crossref","research",title,link,nestedText(m,"abstract"),author,date); out=append(out,a)
		}
		return out
	}}
}
func intNumber(v any) int { switch n:=v.(type) { case json.Number: i,_:=n.Int64(); return int(i); case float64: return int(n) }; return 0 }

func openAlexConnector() SourceConnector {
	return platformConnector{name:"openalex-works", match:func(u *url.URL) bool { return strings.EqualFold(u.Hostname(),"api.openalex.org") && strings.HasPrefix(u.Path,"/works") }, parse:func(body []byte, source string) []Article {
		root,ok:=platformObject(body); if !ok {return nil}; out:=[]Article{}
		for _,raw:=range arrayValue(root["results"]) { m:=mapValue(raw); title:=nestedText(m,"display_name","title"); link:=nestedText(m,"doi","id"); if title=="" {continue}
			author:=""; authors:=arrayValue(m["authorships"]); if len(authors)>0 {author=nestedText(mapValue(mapValue(authors[0])["author"]),"display_name")}
			summary:=nestedText(mapValue(m["open_access"]),"oa_url"); if summary=="" {summary=nestedText(mapValue(m["primary_location"]),"landing_page_url")}
			a:=newPlatformArticle(source,"openalex","research",title,link,summary,author,parseFeedTime(nestedText(m,"publication_date"))); out=append(out,a)
		}; return out
	}}
}

func usgsConnector() SourceConnector {
	return platformConnector{name:"usgs-earthquake-geojson", match:func(u *url.URL) bool { return strings.EqualFold(u.Hostname(),"earthquake.usgs.gov") && strings.HasSuffix(strings.ToLower(u.Path),".geojson") }, parse:func(body []byte, source string) []Article {
		root,ok:=platformObject(body); if !ok {return nil}; out:=[]Article{}
		for _,raw:=range arrayValue(root["features"]) { f:=mapValue(raw); p:=mapValue(f["properties"]); title:=nestedText(p,"title"); link:=nestedText(p,"url"); if title=="" {continue}
			geo:=mapValue(f["geometry"]); coords:=arrayValue(geo["coordinates"]); summary:=nestedText(p,"place")
			if len(coords)>=2 { summary=strings.TrimSpace(summary+"; longitude "+textValue(coords[0])+", latitude "+textValue(coords[1])) }
			ms:=int64(0); switch n:=p["time"].(type) {case float64: ms=int64(n);case json.Number: ms,_=n.Int64()}
			published:=time.Time{}; if ms>0 {published=time.UnixMilli(ms).UTC()}
			a:=newPlatformArticle(source,"usgs","geospatial-event",title,link,summary,"USGS",published); a.ResourceType="geospatial-event"; out=append(out,a)
		}; return out
	}}
}

func nasaEONETConnector() SourceConnector {
	return platformConnector{name:"nasa-eonet-events", match:func(u *url.URL) bool { return strings.EqualFold(u.Hostname(),"eonet.gsfc.nasa.gov") && strings.Contains(u.Path,"/events") }, parse:func(body []byte, source string) []Article {
		root,ok:=platformObject(body); if !ok {return nil}; out:=[]Article{}
		for _,raw:=range arrayValue(root["events"]) { m:=mapValue(raw); title:=nestedText(m,"title"); link:=nestedText(m,"link"); if title=="" {continue}
			summary:=nestedText(m,"description"); geometry:=arrayValue(m["geometry"]); if len(geometry)>0 { g:=mapValue(geometry[len(geometry)-1]); summary=strings.TrimSpace(summary+" "+nestedText(g,"date")+" "+nestedText(mapValue(g["coordinates"]),"coordinates")) }
			published:=time.Time{}; if len(geometry)>0 {published=parseFeedTime(nestedText(mapValue(geometry[len(geometry)-1]),"date"))}
			a:=newPlatformArticle(source,"nasa-eonet","geospatial-event",title,link,summary,"NASA",published); out=append(out,a)
		}; return out
	}}
}

func mastodonConnector() SourceConnector {
	return platformConnector{name:"mastodon-public-api", match:func(u *url.URL) bool { return strings.Contains(u.Path,"/api/v1/timelines/public") || (strings.Contains(u.Path,"/api/v1/accounts/") && strings.Contains(u.Path,"/statuses")) }, parse:func(body []byte, source string) []Article {
		var rows []any; if json.Unmarshal(body,&rows)!=nil {return nil}; out:=[]Article{}
		for _,raw:=range rows { m:=mapValue(raw); title:=htmlToText(nestedText(m,"content")); link:=nestedText(m,"url","uri"); if title=="" || link=="" {continue}
			account:=mapValue(m["account"]); author:=nestedText(account,"display_name","username"); attachments:=arrayValue(m["media_attachments"])
			a:=newPlatformArticle(source,"mastodon","social-post",title,link,"",author,parseFeedTime(nestedText(m,"created_at")))
			if len(attachments)>0 {media:=mapValue(attachments[0]); a.MediaURL=nestedText(media,"url","remote_url"); a.ThumbnailURL=nestedText(media,"preview_url"); a.ResourceType="social-media"}
			out=append(out,a)
		}; return out
	}}
}

func blueskyConnector() SourceConnector {
	return platformConnector{name:"bluesky-public-api", match:func(u *url.URL) bool { return strings.EqualFold(u.Hostname(),"public.api.bsky.app") && strings.Contains(u.Path,"app.bsky.feed.") }, parse:func(body []byte, source string) []Article {
		root,ok:=platformObject(body); if !ok {return nil}; rows:=arrayValue(root["feed"]); if len(rows)==0 {rows=arrayValue(root["posts"])}; out:=[]Article{}
		for _,raw:=range rows { wrapper:=mapValue(raw); post:=mapValue(wrapper["post"]); if len(post)==0 {post=wrapper}; record:=mapValue(post["record"]); authorMap:=mapValue(post["author"])
			title:=nestedText(record,"text"); link:=nestedText(post,"uri"); if link=="" {link=nestedText(record,"uri")}
			author:=nestedText(authorMap,"displayName","handle"); if title=="" || link=="" {continue}
			webLink:=blueskyWebURL(link,nestedText(authorMap,"handle"))
			published:=parseFeedTime(nestedText(post,"indexedAt")); if published.IsZero(){published=parseFeedTime(nestedText(record,"createdAt"))}
			a:=newPlatformArticle(source,"bluesky","social-post",title,webLink,"",author,published)
			embed:=mapValue(post["embed"]); images:=arrayValue(embed["images"]); if len(images)>0 {im:=mapValue(images[0]); a.MediaURL=nestedText(im,"fullsize"); a.ThumbnailURL=nestedText(im,"thumb"); a.ResourceType="social-media"}
			if video:=mapValue(embed["video"]); len(video)>0 { a.MediaURL=nestedText(video,"playlist"); a.ThumbnailURL=nestedText(video,"thumbnail"); a.ResourceType="social-media" }
			if external:=mapValue(embed["external"]); len(external)>0 {a.MediaURL=nestedText(external,"uri"); a.ThumbnailURL=nestedText(external,"thumb"); a.ResourceType="social-media"}
			out=append(out,a)
		}; return out
	}}
}

func blueskyWebURL(uri, handle string) string {
	parts:=strings.Split(uri,"/")
	if len(parts)<5 || parts[0]!="at:" || parts[3]!="app.bsky.feed.post" { return "" }
	if handle=="" { return "" }
	return "https://bsky.app/profile/"+url.PathEscape(handle)+"/post/"+url.PathEscape(parts[len(parts)-1])
}
