package main

import (
	"encoding/json"
	"net/http/httptest"
	"testing"
	"time"
)

func TestTimelineAndSourceRegistryEndpointsExposePaginationAndHealth(t *testing.T) {
	now:=time.Now().UTC()
	s:=&State{
		sources:map[string]Source{
			"https://healthy.example/feed":{URL:"https://healthy.example/feed",Category:"test",Adapter:"xml-feed",Enabled:true,LastSuccess:now,HTTPStatus:200},
			"https://broken.example/feed":{URL:"https://broken.example/feed",Category:"test",Adapter:"xml-feed",Enabled:true,FailureCount:3,LastError:"upstream unavailable",HTTPStatus:503},
		},
		articles:map[string]Article{
			"1":{ID:"1",Title:"Newest",URL:"https://example.org/1",CollectedAt:now},
			"2":{ID:"2",Title:"Older",URL:"https://example.org/2",CollectedAt:now.Add(-time.Hour)},
		},
	}
	req:=httptest.NewRequest("GET","/api/v1/articles?limit=1&offset=1",nil)
	rec:=httptest.NewRecorder(); s.listArticles(rec,req)
	var page struct { Items []Article `json:"items"`; Total int `json:"total"`; HasMore bool `json:"has_more"`; NextOffset int `json:"next_offset"` }
	if err:=json.Unmarshal(rec.Body.Bytes(),&page);err!=nil {t.Fatal(err)}
	if len(page.Items)!=1 || page.Items[0].Title!="Older" || page.Total!=2 || page.HasMore || page.NextOffset!=2 {t.Fatalf("unexpected timeline page: %#v",page)}

	sourceRec:=httptest.NewRecorder(); s.listSources(sourceRec,httptest.NewRequest("GET","/api/v1/sources",nil))
	var sources struct { Items []Source `json:"items"`; Count int `json:"count"` }
	if err:=json.Unmarshal(sourceRec.Body.Bytes(),&sources);err!=nil {t.Fatal(err)}
	if sources.Count!=2 || len(sources.Items)!=2 {t.Fatalf("unexpected source inventory: %#v",sources)}

	statusRec:=httptest.NewRecorder(); s.status(statusRec,httptest.NewRequest("GET","/api/v1/status",nil))
	var status map[string]any
	if err:=json.Unmarshal(statusRec.Body.Bytes(),&status);err!=nil {t.Fatal(err)}
	if status["healthy_sources"]!=float64(1) || status["failed_sources"]!=float64(1) {t.Fatalf("unexpected health counts: %#v",status)}
}
