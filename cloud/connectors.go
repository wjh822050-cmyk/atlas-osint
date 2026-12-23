package main

import (
	"bytes"
	"encoding/csv"
	"encoding/json"
	"encoding/xml"
	"mime"
	"net/url"
	"regexp"
	"strconv"
	"strings"
	"time"
)

// SourceConnector normalizes a supported public source format into the common Article model.
type SourceConnector interface {
	Name() string
	Match(contentType, source string, body []byte) bool
	Parse(body []byte, source string) []Article
}

type feedConnector struct{}
func (feedConnector) Name() string { return "xml-feed" }
func (feedConnector) Match(contentType, source string, body []byte) bool {
	ct,_,_:=mime.ParseMediaType(contentType)
	prefix:=strings.ToLower(strings.TrimSpace(string(body)))
	return strings.Contains(ct,"rss") || strings.Contains(ct,"atom") || strings.HasPrefix(prefix,"<?xml") || strings.HasPrefix(prefix,"<rss") || strings.HasPrefix(prefix,"<feed")
}
func (feedConnector) Parse(body []byte, source string) []Article {
	var out []Article
	var rx rss
	if xml.Unmarshal(body,&rx)==nil {
		for _,item:=range rx.Items {
			link:=item.Link;if link=="" {link=item.GUID}
			if item.Creator!="" {item.Author=item.Creator}
			resolved:=resolveFeedURL(source,link);if resolved=="" || strings.TrimSpace(item.Title)=="" {continue}
			out=append(out,Article{ID:resolved,Title:strings.TrimSpace(item.Title),Summary:strings.TrimSpace(item.Description),Author:strings.TrimSpace(item.Author),URL:resolved,Source:source,Published:parseFeedTime(item.PubDate),CollectedAt:time.Now().UTC()})
		}
	}
	var ax atom
	if xml.Unmarshal(body,&ax)==nil {
		for _,item:=range ax.Entries {
			link:=item.ID
			for _,candidate:=range item.Links {if candidate.Rel=="" || candidate.Rel=="alternate" {link=candidate.Href;break}}
			published:=parseFeedTime(item.Published);if published.IsZero(){published=parseFeedTime(item.Updated)}
			resolved:=resolveFeedURL(source,link);if resolved=="" || strings.TrimSpace(item.Title)=="" {continue}
			platform,kind,mediaURL:="","article",""
			if u,err:=url.Parse(source); err==nil && (strings.EqualFold(u.Hostname(),"youtube.com") || strings.EqualFold(u.Hostname(),"www.youtube.com")) { platform="youtube"; kind="video"; mediaURL=resolved }
			thumbnail:=resolveFeedURL(source,item.MediaGroup.Thumbnail.URL)
			out=append(out,Article{ID:resolved,Title:strings.TrimSpace(item.Title),Summary:strings.TrimSpace(item.Summary),Author:strings.TrimSpace(item.Author.Name),URL:resolved,Source:source,Platform:platform,ResourceType:kind,MediaURL:mediaURL,ThumbnailURL:thumbnail,Published:published,CollectedAt:time.Now().UTC()})
		}
	}
	return out
}

type jsonFeedConnector struct{}
func (jsonFeedConnector) Name() string { return "json-feed" }
func (jsonFeedConnector) Match(contentType, source string, body []byte) bool {
	lower:=strings.ToLower(string(body))
	return strings.Contains(lower,"jsonfeed.org/version") || strings.Contains(strings.ToLower(contentType),"jsonfeed")
}
func (jsonFeedConnector) Parse(body []byte, source string) []Article { return parseJSONFeed(body,source) }

type jsonDocumentConnector struct{}
func (jsonDocumentConnector) Name() string { return "json-document" }
func (jsonDocumentConnector) Match(contentType, source string, body []byte) bool {
	ct,_,_:=mime.ParseMediaType(contentType)
	trimmed:=bytes.TrimSpace(body)
	return strings.Contains(ct,"json") || (len(trimmed)>0 && (trimmed[0]=='{' || trimmed[0]=='['))
}
func (jsonDocumentConnector) Parse(body []byte, source string) []Article {
	var root any
	dec:=json.NewDecoder(bytes.NewReader(body));dec.UseNumber()
	if dec.Decode(&root)!=nil {return nil}
	rows:=collectJSONRecords(root,0)
	out:=make([]Article,0,len(rows))
	for i,row:=range rows {
		title:=firstJSONText(row,"title","headline","name","subject")
		if title=="" {continue}
		link:=firstJSONText(row,"url","link","permalink","web_url")
		if link=="" {link=source+"#record-"+strconv.Itoa(i+1)} else {link=resolveFeedURL(source,link)}
		if link=="" {continue}
		bodyText:=firstJSONText(row,"articleBody","body","content","text","full_text")
		summary:=firstJSONText(row,"description","summary","abstract","excerpt")
		if summary=="" {summary=bodyText;if len(summary)>500 {summary=summary[:500]}}
		out=append(out,Article{ID:link,Title:title,Summary:summary,Body:bodyText,Author:firstJSONText(row,"author","byline"),URL:link,Source:source,Published:parseFeedTime(firstJSONText(row,"datePublished","published","published_at","created_at","date","updated")),CollectedAt:time.Now().UTC()})
	}
	return out
}
func collectJSONRecords(value any,depth int) []map[string]any {
	if depth>5 {return nil}
	switch v:=value.(type) {
	case []any:
		out:=make([]map[string]any,0,len(v))
		for _,item:=range v {if row,ok:=item.(map[string]any);ok {out=append(out,row)}}
		if len(out)>0 {return out}
		for _,item:=range v {out=append(out,collectJSONRecords(item,depth+1)...)}
		return out
	case map[string]any:
		for _,key:=range []string{"items","results","articles","records","entries","data"} {
			if nested,ok:=v[key];ok {if rows:=collectJSONRecords(nested,depth+1);len(rows)>0{return rows}}
		}
	}
	return nil
}
func firstJSONText(row map[string]any,keys ...string) string {
	for _,key:=range keys {
		v,ok:=row[key];if !ok || v==nil {continue}
		switch value:=v.(type) {
		case string: if strings.TrimSpace(value)!="" {return strings.TrimSpace(value)}
		case json.Number: return value.String()
		case map[string]any:
			if name,ok:=value["name"].(string);ok {return strings.TrimSpace(name)}
			if id,ok:=value["@id"].(string);ok {return strings.TrimSpace(id)}
		}
	}
	return ""
}

type jsonLDConnector struct{}
var jsonLDScriptRE=regexp.MustCompile(`(?is)<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>`)
func (jsonLDConnector) Name() string { return "json-ld" }
func (jsonLDConnector) Match(contentType,source string,body []byte) bool { return jsonLDScriptRE.Match(body) }
func (jsonLDConnector) Parse(body []byte,source string) []Article {
	matches:=jsonLDScriptRE.FindAllSubmatch(body,100)
	out:=[]Article{}
	for _,match:=range matches {
		var root any
		dec:=json.NewDecoder(bytes.NewReader(match[1]));dec.UseNumber()
		if dec.Decode(&root)!=nil {continue}
		for _,row:=range collectJSONLDObjects(root,0) {
			title:=firstJSONText(row,"headline","name","title");if title=="" {continue}
			link:=firstJSONText(row,"url","@id")
			if link=="" {if page,ok:=row["mainEntityOfPage"].(map[string]any);ok {link=firstJSONText(page,"@id","url")}}
			if link=="" {link=source} else {link=resolveFeedURL(source,link)}
			if link=="" {continue}
			bodyText:=firstJSONText(row,"articleBody","text")
			out=append(out,Article{ID:link,Title:title,Summary:firstJSONText(row,"description"),Body:bodyText,Author:firstJSONText(row,"author"),URL:link,Source:source,Published:parseFeedTime(firstJSONText(row,"datePublished","dateCreated","dateModified")),CollectedAt:time.Now().UTC()})
		}
	}
	return out
}
func collectJSONLDObjects(value any,depth int) []map[string]any {
	if depth>6 {return nil}
	switch v:=value.(type) {
	case map[string]any:
		out:=[]map[string]any{}
		if firstJSONText(v,"headline","name","title")!="" {out=append(out,v)}
		for _,key:=range []string{"@graph","mainEntity","mainEntityOfPage","itemListElement"} {if nested,ok:=v[key];ok {out=append(out,collectJSONLDObjects(nested,depth+1)...)}}
		return out
	case []any:
		out:=[]map[string]any{};for _,item:=range v {out=append(out,collectJSONLDObjects(item,depth+1)...)};return out
	}
	return nil
}

type csvConnector struct{}
func (csvConnector) Name() string { return "csv-dataset" }
func (csvConnector) Match(contentType,source string,body []byte) bool {
	ct,_,_:=mime.ParseMediaType(contentType)
	return strings.Contains(ct,"csv") || strings.HasSuffix(strings.ToLower(strings.Split(source,"?")[0]),".csv")
}
func (csvConnector) Parse(body []byte,source string) []Article {
	r:=csv.NewReader(bytes.NewReader(body));r.FieldsPerRecord=-1
	rows,err:=r.ReadAll();if err!=nil || len(rows)<2 {return nil}
	headers:=make([]string,len(rows[0]));for i,h:=range rows[0] {headers[i]=normalizeColumn(h)}
	index:=func(names ...string) int {for i,h:=range headers {for _,name:=range names {if h==name{return i}}};return -1}
	titleCol:=index("title","headline","name","subject")
	if titleCol<0 {return nil}
	urlCol:=index("url","link","permalink","web_url")
	bodyCol:=index("body","content","article_body","text","full_text")
	summaryCol:=index("description","summary","abstract","excerpt")
	dateCol:=index("date_published","published","published_at","date","updated","created_at")
	authorCol:=index("author","byline","creator")
	out:=[]Article{}
	for rowNo,row:=range rows[1:] {
		get:=func(i int) string {if i<0 || i>=len(row) {return ""};return strings.TrimSpace(row[i])}
		title:=get(titleCol);if title=="" {continue}
		link:=get(urlCol);if link=="" {link=source+"#row-"+strconv.Itoa(rowNo+1)} else {link=resolveFeedURL(source,link)}
		if link=="" {continue}
		bodyText:=get(bodyCol);summary:=get(summaryCol);if summary=="" {summary=bodyText;if len(summary)>500 {summary=summary[:500]}}
		out=append(out,Article{ID:link,Title:title,Summary:summary,Body:bodyText,Author:get(authorCol),URL:link,Source:source,Published:parseFeedTime(get(dateCol)),CollectedAt:time.Now().UTC()})
	}
	return out
}
func normalizeColumn(raw string) string {
	raw=strings.ToLower(strings.TrimSpace(raw));raw=strings.ReplaceAll(raw," ","_");raw=strings.ReplaceAll(raw,"-","_")
	return raw
}

type calendarConnector struct{}
func (calendarConnector) Name() string { return "icalendar" }
func (calendarConnector) Match(contentType,source string,body []byte) bool {
	ct,_,_:=mime.ParseMediaType(contentType)
	return strings.Contains(ct,"calendar") || strings.HasSuffix(strings.ToLower(strings.Split(source,"?")[0]),".ics") || bytes.Contains(body,[]byte("BEGIN:VCALENDAR"))
}
func (calendarConnector) Parse(body []byte,source string) []Article {
	lines:=strings.Split(strings.ReplaceAll(string(body),"\r\n","\n"),"\n")
	unfolded:=[]string{}
	for _,line:=range lines {if (strings.HasPrefix(line," ")||strings.HasPrefix(line,"\t")) && len(unfolded)>0 {unfolded[len(unfolded)-1]+=strings.TrimLeft(line," \t")} else {unfolded=append(unfolded,line)}}
	out:=[]Article{};event:=map[string]string{};inside:=false
	flush:=func(){title:=icalUnescape(event["SUMMARY"]);if title=="" {return};link:=event["URL"];if link=="" {link=source+"#event-"+strconv.Itoa(len(out)+1)} else {link=resolveFeedURL(source,link)};if link=="" {return};description:=icalUnescape(event["DESCRIPTION"]);location:=icalUnescape(event["LOCATION"]);if location!="" {description=strings.TrimSpace(description+" Location: "+location)};out=append(out,Article{ID:link,Title:title,Summary:description,Body:description,Author:icalUnescape(event["ORGANIZER"]),URL:link,Source:source,Published:parseICalTime(event["DTSTART"]),CollectedAt:time.Now().UTC()})}
	for _,line:=range unfolded {
		if line=="BEGIN:VEVENT" {inside=true;event=map[string]string{};continue}
		if line=="END:VEVENT" {if inside {flush()};inside=false;continue}
		if !inside {continue}
		parts:=strings.SplitN(line,":",2);if len(parts)!=2 {continue}
		key:=strings.ToUpper(strings.Split(parts[0],";")[0]);if _,exists:=event[key];!exists {event[key]=parts[1]}
	}
	return out
}
func icalUnescape(v string) string {
	v=strings.ReplaceAll(v,"\\n"," ");v=strings.ReplaceAll(v,"\\N"," ");v=strings.ReplaceAll(v,"\\, ",", ");v=strings.ReplaceAll(v,"\\,",",");v=strings.ReplaceAll(v,"\\;",";");v=strings.ReplaceAll(v,"\\\\","\\")
	return strings.TrimSpace(v)
}
func parseICalTime(raw string) time.Time {
	raw=strings.TrimSpace(raw);if raw=="" {return time.Time{}}
	for _,layout:=range []string{time.RFC3339,"20060102T150405Z","20060102T150405","20060102"} {if v,err:=time.Parse(layout,raw);err==nil{return v.UTC()}}
	return time.Time{}
}

type htmlConnector struct{}
func (htmlConnector) Name() string { return "html-page" }
func (htmlConnector) Match(contentType,source string,body []byte) bool {
	ct,_,_:=mime.ParseMediaType(contentType)
	return strings.Contains(ct,"html") || bytes.Contains(bytes.ToLower(body),[]byte("<html"))
}
func (htmlConnector) Parse(body []byte,source string) []Article {
	title,summary,bodyText:=extractPage(string(body));if title=="" || len(bodyText)<160 {return nil}
	media, thumb, language := extractMediaMetadata(body, source)
	kind := "article"
	if media != "" || thumb != "" { kind = "media" }
	return []Article{{ID:source,Title:title,Summary:summary,Body:bodyText,URL:source,Source:source,ResourceType:kind,MediaURL:media,ThumbnailURL:thumb,Language:language,CollectedAt:time.Now().UTC()}}
}

var defaultSourceConnectors=[]SourceConnector{
	ckanConnector(),crossrefConnector(),openAlexConnector(),usgsConnector(),nasaEONETConnector(),mastodonConnector(),blueskyConnector(),redditConnector(),peerTubeConnector(),worldBankConnector(),
	feedConnector{},jsonFeedConnector{},jsonLDConnector{},jsonDocumentConnector{},csvConnector{},calendarConnector{},htmlConnector{},
}

func parseWithConnectors(body []byte,contentType,source string) []Article {
	for _,connector:=range defaultSourceConnectors {
		if connector.Match(contentType,source,body) {
			if parsed:=connector.Parse(body,source); len(parsed)>0 { return parsed }
		}
	}
	return nil
}

var (
	ogImageRE = regexp.MustCompile(`(?is)<meta[^>]+(?:property|name)=["'](?:og:image|twitter:image)["'][^>]+content=["']([^"']+)["']`)
	ogVideoRE = regexp.MustCompile(`(?is)<meta[^>]+(?:property|name)=["']og:video(?::url)?["'][^>]+content=["']([^"']+)["']`)
	ogLanguageRE = regexp.MustCompile(`(?is)<html[^>]+lang=["']([^"']+)["']`)
)
func extractMediaMetadata(body []byte, source string) (string,string,string) {
	image:=""; video:=""; language:=""
	if m:=ogImageRE.FindSubmatch(body); len(m)>1 { image=resolveFeedURL(source,htmlUnescape(string(m[1]))) }
	if m:=ogVideoRE.FindSubmatch(body); len(m)>1 { video=resolveFeedURL(source,htmlUnescape(string(m[1]))) }
	if m:=ogLanguageRE.FindSubmatch(body); len(m)>1 { language=strings.TrimSpace(string(m[1])) }
	return videoOrImage(video,image), image, language
}
func videoOrImage(video,image string) string { if video!="" { return video }; return image }
func htmlUnescape(s string) string { return strings.ReplaceAll(strings.ReplaceAll(s,"&amp;","&"),"&#x2F;","/") }

func sourceAdapterForURL(raw string) (string,string,string) {
	u,err:=url.Parse(raw); if err!=nil { return "generic-http","","document" }
	host:=strings.ToLower(u.Hostname()); path:=strings.ToLower(u.Path)
	switch {
	case (host=="youtube.com" || host=="www.youtube.com") && strings.Contains(path,"/feeds/videos.xml"): return "youtube-atom-feed","youtube","video"
	case host=="api.worldbank.org": return "world-bank-indicators","world-bank","dataset"
	case host=="catalog.data.gov": return "ckan-open-data-catalog","data.gov","dataset"
	case (host=="www.reddit.com" || host=="reddit.com") && strings.HasSuffix(path,".json"): return "reddit-public-json","reddit","social-post"
	case strings.Contains(path,"/api/v1/videos"): return "peertube-public-api","peertube","video"
	case host=="api.crossref.org": return "crossref-works","crossref","research"
	case host=="api.openalex.org": return "openalex-works","openalex","research"
	case host=="earthquake.usgs.gov": return "usgs-earthquake-geojson","usgs","geospatial-event"
	case host=="eonet.gsfc.nasa.gov": return "nasa-eonet-events","nasa-eonet","geospatial-event"
	case host=="public.api.bsky.app": return "bluesky-public-api","bluesky","social-post"
	case strings.Contains(path,"/api/v1/timelines/public") || (strings.Contains(path,"/api/v1/accounts/") && strings.Contains(path,"/statuses")): return "mastodon-public-api","mastodon","social-post"
	case strings.HasSuffix(path,".csv"): return "csv-dataset","","dataset"
	case strings.HasSuffix(path,".ics"): return "icalendar","","event"
	case strings.HasSuffix(path,".geojson"): return "geojson","","geospatial-data"
	default: return "auto-detect","","document"
	}
}
