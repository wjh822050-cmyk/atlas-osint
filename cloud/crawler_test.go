package main

import (
 "testing"
 "time"
)

func TestRobotsWildcardRules(t *testing.T) {
 p:=parseRobots("User-agent: *\nDisallow: /private\nAllow: /private/public\nCrawl-delay: 2\nSitemap: https://example.org/sitemap.xml")
 if policyAllowed(p,"/private/a") {t.Fatal("private path should be blocked")}
 if !policyAllowed(p,"/private/public/story") {t.Fatal("more specific allow should win")}
 if p.delay!=2*time.Second || len(p.sitemaps)!=1 {t.Fatalf("policy fields missing: %#v",p)}
}
func TestRobotsDoesNotApplyNamedAgentRulesToWildcard(t *testing.T) {
 p:=parseRobots("User-agent: SpecialBot\nDisallow: /\nUser-agent: *\nAllow: /")
 if !policyAllowed(p,"/news") {t.Fatal("named-agent rules must not block wildcard crawler")}
}
func TestExtractPageBody(t *testing.T) {
 title,summary,body:=extractPage("<html><head><title>Example &amp; News</title><meta name=\"description\" content=\"A summary\"></head><body><script>ignore me</script><article>"+repeatText("public report ",20)+"</article></body></html>")
 if title!="Example & News" || summary!="A summary" || len(body)<160 {t.Fatalf("unexpected extraction: %q %q %d",title,summary,len(body))}
}
func repeatText(s string,n int) string {out:="";for i:=0;i<n;i++{out+=s};return out}
