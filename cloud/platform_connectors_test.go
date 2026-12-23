package main

import (
	"net/url"
	"strings"
	"testing"
)

func TestSpecializedPublicPlatformConnectors(t *testing.T) {
	tests:=[]struct{name,source,body,wantTitle,wantPlatform,wantType string}{
		{"CKAN","https://catalog.data.gov/api/3/action/package_search?rows=1",`{"result":{"results":[{"title":"Public dataset","name":"public-dataset","notes":"Open government data","organization":{"title":"US agency"},"resources":[{"url":"https://data.example.gov/dataset.csv"}]}]}}`,"Public dataset","data.gov","dataset"},
		{"Crossref","https://api.crossref.org/works?rows=1",`{"message":{"items":[{"title":["Research paper"],"URL":"https://doi.org/10.1000/example","author":[{"given":"Ada","family":"Lovelace"}],"published":{"date-parts":[[2026,12,23]]}}]}}`,"Research paper","crossref","research"},
		{"OpenAlex","https://api.openalex.org/works?per-page=1",`{"results":[{"display_name":"OpenAlex study","id":"https://openalex.org/W123","publication_date":"2026-12-23","authorships":[{"author":{"display_name":"Grace Hopper"}}]}]}`,"OpenAlex study","openalex","research"},
		{"USGS","https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/all_hour.geojson",`{"features":[{"properties":{"title":"M 4.2 - Public earthquake","url":"https://earthquake.usgs.gov/event/abc","place":"Near coast","time":1798020000000},"geometry":{"type":"Point","coordinates":[12.3,45.6,10]}}]}`,"M 4.2 - Public earthquake","usgs","geospatial-event"},
		{"NASA EONET","https://eonet.gsfc.nasa.gov/api/v3/events?status=open",`{"events":[{"title":"Wildfire event","link":"https://eonet.gsfc.nasa.gov/event/1","description":"Public event"}]}`,"Wildfire event","nasa-eonet","geospatial-event"},
		{"Mastodon","https://mastodon.social/api/v1/timelines/public",`[{"content":"<p>Public post</p>","url":"https://mastodon.social/@public/1","created_at":"2026-12-23T10:00:00Z","account":{"username":"public"},"media_attachments":[{"type":"image","url":"https://cdn.example.org/image.jpg","preview_url":"https://cdn.example.org/thumb.jpg"}]}]`,"Public post","mastodon","social-media"},
		{"Bluesky","https://public.api.bsky.app/xrpc/app.bsky.feed.searchPosts?q=public",`{"posts":[{"uri":"at://did:plc:abc/app.bsky.feed.post/rkey","indexedAt":"2026-12-23T10:00:00Z","author":{"handle":"public.example"},"record":{"text":"Bluesky public post"}}]}`,"Bluesky public post","bluesky","social-post"},
	}
	for _,tc:=range tests { t.Run(tc.name,func(t *testing.T){
		items:=parseWithConnectors([]byte(tc.body),"application/json",tc.source)
		if len(items)!=1 {t.Fatalf("expected one normalized item, got %#v",items)}
		got:=items[0]
		if got.Title!=tc.wantTitle || got.Platform!=tc.wantPlatform || got.ResourceType!=tc.wantType {t.Fatalf("unexpected normalized item: %#v",got)}
		if got.URL=="" || got.ID=="" {t.Fatalf("missing stable public item URL: %#v",got)}
		if tc.name=="Bluesky" && !strings.Contains(got.URL,"bsky.app/profile/public.example/post/rkey") {t.Fatalf("Bluesky permalink not normalized: %q",got.URL)}
		if tc.name=="Mastodon" && (got.MediaURL=="" || got.ThumbnailURL=="") {t.Fatalf("media attachment metadata missing: %#v",got)}
	}) }
}

func TestHTMLMediaMetadataIsNormalized(t *testing.T) {
	body:=[]byte(`<html lang="en"><head><title>Video report</title><meta property="og:image" content="/images/preview.jpg"><meta property="og:video" content="https://cdn.example.org/video.mp4"></head><body><article>`+strings.Repeat("Public report text ",15)+`</article></body></html>`)
	items:=parseWithConnectors(body,"text/html","https://news.example.org/story")
	if len(items)!=1 {t.Fatalf("expected one HTML item, got %#v",items)}
	if items[0].ResourceType!="media" || items[0].MediaURL!="https://cdn.example.org/video.mp4" || items[0].ThumbnailURL!="https://news.example.org/images/preview.jpg" || items[0].Language!="en" {t.Fatalf("media metadata was not extracted: %#v",items[0])}
}

func TestStructuredLinkDiscovery(t *testing.T) {
	base,_:=url.Parse("https://agency.example.org/")
	body:=[]byte(`<html><head><link rel="alternate" type="application/rss+xml" href="/news.xml"><link rel="api" type="application/json" href="/api/v1/data"><link rel="alternate" type="text/csv" href="/dataset.csv"><link rel="stylesheet" href="/site.css"></head></html>`)
	got:=discoverLinks(body,base)
	if len(got)!=3 {t.Fatalf("expected three structured endpoints, got %#v",got)}
}

func TestSourceAdapterClassification(t *testing.T) {
	tests:=[]struct{url,adapter,platform,kind string}{
		{"https://catalog.data.gov/api/3/action/package_search?rows=1","ckan-open-data-catalog","data.gov","dataset"},
		{"https://api.crossref.org/works?rows=1","crossref-works","crossref","research"},
		{"https://api.openalex.org/works","openalex-works","openalex","research"},
		{"https://public.api.bsky.app/xrpc/app.bsky.feed.searchPosts","bluesky-public-api","bluesky","social-post"},
		{"https://earthquake.usgs.gov/earthquakes/feed/all.geojson","usgs-earthquake-geojson","usgs","geospatial-event"},
	}
	for _,tc:=range tests {a,p,k:=sourceAdapterForURL(tc.url);if a!=tc.adapter||p!=tc.platform||k!=tc.kind {t.Errorf("%s: got %q %q %q",tc.url,a,p,k)}}
}

func TestYouTubeAtomFeedCapturesVideoMetadata(t *testing.T) {
	body:=[]byte(`<feed xmlns="http://www.w3.org/2005/Atom" xmlns:media="http://search.yahoo.com/mrss/"><entry><title>Channel video</title><id>yt:video:abc</id><link rel="alternate" href="https://www.youtube.com/watch?v=abc"/><published>2026-12-23T12:00:00Z</published><media:group><media:thumbnail url="https://i.ytimg.com/vi/abc/hqdefault.jpg"/></media:group></entry></feed>`)
	source:="https://www.youtube.com/feeds/videos.xml?channel_id=UCexample"
	items:=parseWithConnectors(body,"application/atom+xml",source)
	if len(items)!=1 {t.Fatalf("expected one YouTube video, got %#v",items)}
	if items[0].Platform!="youtube" || items[0].ResourceType!="video" || items[0].MediaURL!="https://www.youtube.com/watch?v=abc" || items[0].ThumbnailURL!="https://i.ytimg.com/vi/abc/hqdefault.jpg" {t.Fatalf("YouTube media metadata missing: %#v",items[0])}
	adapter,platform,kind:=sourceAdapterForURL(source)
	if adapter!="youtube-atom-feed" || platform!="youtube" || kind!="video" {t.Fatalf("unexpected YouTube source classification: %q %q %q",adapter,platform,kind)}
}

func TestCrawlerAllowsOnlyRecognizedExternalMediaHosts(t *testing.T) {
	for _,host:=range []string{"youtube.com","www.youtube.com","youtu.be","vimeo.com","dailymotion.com"} {
		if !isPublicMediaHost(host) {t.Errorf("expected %s to be an allowed public media host",host)}
	}
	for _,host:=range []string{"evil.example","localhost","example.com"} {
		if isPublicMediaHost(host) {t.Errorf("unexpected media host allow: %s",host)}
	}
}

func TestAdditionalPublicPlatformAndInstitutionAdapters(t *testing.T) {
	tests:=[]struct{name,source,body,title,platform,kind string}{
		{"Reddit","https://www.reddit.com/r/worldnews/new.json?limit=10",`{"data":{"children":[{"data":{"title":"Public discussion","permalink":"/r/worldnews/comments/abc/topic/","selftext":"Publicly accessible post","author":"reader","created_utc":1798020000}}],"after":"cursor-2"}}`,"Public discussion","reddit","social-post"},
		{"PeerTube","https://video.example.org/api/v1/videos?count=10",`{"data":[{"name":"Public video","url":"https://video.example.org/w/abc","description":"Public media","publishedAt":"2026-12-23T12:00:00Z","thumbnailPath":"/lazy-static/thumbnails/abc.jpg","account":{"displayName":"Publisher"}}]}`,"Public video","peertube","video"},
		{"World Bank","https://api.worldbank.org/v2/country/all/indicator/NY.GDP.PCAP.CD?format=json",`[{"page":1,"pages":2},[{"country":{"value":"Germany"},"indicator":{"value":"GDP per capita"},"date":"2025","value":52000}]]`,"GDP per capita — Germany (2025)","world-bank","dataset-observation"},
	}
	for _,tc:=range tests {t.Run(tc.name,func(t *testing.T){
		items:=parseWithConnectors([]byte(tc.body),"application/json",tc.source)
		if len(items)!=1 {t.Fatalf("expected one normalized item, got %#v",items)}
		got:=items[0]
		if got.Title!=tc.title || got.Platform!=tc.platform || got.ResourceType!=tc.kind {t.Fatalf("unexpected normalized record: %#v",got)}
		if got.URL=="" || got.ID=="" {t.Fatalf("missing normalized identity: %#v",got)}
		if tc.name=="PeerTube" && got.ThumbnailURL!="https://video.example.org/lazy-static/thumbnails/abc.jpg" {t.Fatalf("PeerTube thumbnail not resolved: %#v",got)}
		if tc.name=="World Bank" && got.ID==got.URL {t.Fatalf("World Bank observations need distinct stable IDs: %#v",got)}
	})}
}

func TestWorldBankPaginationURL(t *testing.T) {
	next:=nextPageURL(nil,[]byte(`[{"page":2,"pages":5},[]]`),"https://api.worldbank.org/v2/country/all/indicator/X?format=json&per_page=100&page=2")
	if !strings.Contains(next,"page=3") {t.Fatalf("expected page 3 cursor, got %q",next)}
}

func TestRedditCursorPaginationURL(t *testing.T) {
	next:=nextPageURL(nil,[]byte(`{"data":{"after":"t3_abc"}}`),"https://www.reddit.com/r/worldnews/new.json?limit=100")
	if !strings.Contains(next,"after=t3_abc") {t.Fatalf("expected Reddit after cursor, got %q",next)}
}

func TestAcademicCursorPaginationURLs(t *testing.T) {
	crossref:=nextPageURL(nil,[]byte(`{"message":{"next-cursor":"opaque+cursor"}}`),"https://api.crossref.org/works?rows=100")
	if !strings.Contains(crossref,"cursor=opaque%2Bcursor") {t.Fatalf("expected Crossref cursor, got %q",crossref)}
	openalex:=nextPageURL(nil,[]byte(`{"meta":{"next_cursor":"Wxyz"}}`),"https://api.openalex.org/works?per-page=100")
	if !strings.Contains(openalex,"cursor=Wxyz") {t.Fatalf("expected OpenAlex cursor, got %q",openalex)}
	bluesky:=nextPageURL(nil,[]byte(`{"cursor":"bsky-next"}`),"https://public.api.bsky.app/xrpc/app.bsky.feed.searchPosts?q=topic")
	if !strings.Contains(bluesky,"cursor=bsky-next") {t.Fatalf("expected Bluesky cursor, got %q",bluesky)}
}

func TestPeerTubeOffsetPaginationURL(t *testing.T) {
	next:=nextPageURL(nil,[]byte(`{"total":250,"page":1,"count":100,"data":[]}`),"https://video.example.org/api/v1/videos?count=100&page=1")
	if !strings.Contains(next,"page=2") {t.Fatalf("expected PeerTube page 2, got %q",next)}
}

func TestCKANCatalogDiscoversResourceURLs(t *testing.T) {
	body:=[]byte(`{"result":{"results":[{"resources":[{"url":"https://data.example.gov/a.csv"},{"url":"https://data.example.gov/b.json"}]},{"resources":[{"url":"https://data.example.gov/a.csv"}]}]}}`)
	got:=discoverCatalogResources(body,"https://catalog.data.gov/api/3/action/package_search")
	if len(got)!=2 || got[0]!="https://data.example.gov/a.csv" || got[1]!="https://data.example.gov/b.json" {t.Fatalf("unexpected discovered dataset resources: %#v",got)}
}
