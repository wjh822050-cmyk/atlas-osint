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
