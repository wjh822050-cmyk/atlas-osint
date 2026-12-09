interface Env {
  DB: D1Database;
}

interface Article {
  id: string;
  title: string;
  link: string;
  publishedAt: string;
  summary: string;
  categories: string[];
}

const FEED_URL = "https://www.voachinese.com/api/zm_yql-vomx-tpeybti";
const MAX_FEED_ITEMS = 100;
const DEFAULT_PAGE_SIZE = 30;
const MAX_PAGE_SIZE = 100;
const CATEGORY_ORDER = [
  "政治", "军事与安全", "司法", "国际关系", "经济与金融",
  "科技与产业", "社会与民生", "历史", "历史争议事件",
  "环境与气候", "健康与医学", "教育、文化与体育", "待判定"
];

export default {
  async scheduled(_controller: ScheduledController, env: Env, ctx: ExecutionContext) {
    ctx.waitUntil(archiveLatestFeed(env));
  },

  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") {
      return new Response(null, { headers: corsHeaders() });
    }
    if (request.method !== "GET") return json({ error: "Method not allowed" }, 405);

    if (url.pathname === "/health") {
      return json({ ok: true, service: "atlas-osint-news-archive" });
    }
    if (url.pathname === "/api/categories") {
      const rows = await env.DB.prepare(
        "SELECT category, COUNT(*) AS count FROM article_categories GROUP BY category"
      ).all<{ category: string; count: number }>();
      const counts = new Map(rows.results.map(row => [row.category, row.count]));
      return json({
        categories: CATEGORY_ORDER
          .filter(category => (counts.get(category) ?? 0) > 0)
          .map(category => ({ name: category, count: counts.get(category) ?? 0 }))
      });
    }
    if (url.pathname === "/api/articles") {
      const category = (url.searchParams.get("category") ?? "").trim();
      const limit = Math.min(Math.max(Number(url.searchParams.get("limit") ?? DEFAULT_PAGE_SIZE), 1), MAX_PAGE_SIZE);
      const offset = Math.max(Number(url.searchParams.get("offset") ?? 0), 0);
      if (!category || !CATEGORY_ORDER.includes(category)) {
        return json({ error: "A valid category parameter is required" }, 400);
      }
      const result = await env.DB.prepare(
        `SELECT a.id, a.title, a.link, a.published_at AS publishedAt,
                a.summary, a.source, a.archived_at AS archivedAt
         FROM articles a
         INNER JOIN article_categories c ON c.article_id = a.id
         WHERE c.category = ?
         ORDER BY COALESCE(a.published_at, a.archived_at) DESC
         LIMIT ? OFFSET ?`
      ).bind(category, limit, offset).all();
      const count = await env.DB.prepare(
        "SELECT COUNT(*) AS total FROM article_categories WHERE category = ?"
      ).bind(category).first<{ total: number }>();
      return json({ category, total: count?.total ?? 0, limit, offset, articles: result.results });
    }
    return json({ error: "Not found" }, 404);
  }
};

async function archiveLatestFeed(env: Env): Promise<void> {
  const response = await fetch(FEED_URL, {
    headers: { "User-Agent": "ATLAS-OSINT-News-Archive/1.0", "Accept": "application/rss+xml, application/xml, text/xml" }
  });
  if (!response.ok) throw new Error(`VOA RSS returned HTTP ${response.status}`);
  const xml = await response.text();
  const articles = parseRss(xml).slice(0, MAX_FEED_ITEMS);
  if (!articles.length) throw new Error("No valid VOA RSS articles found");

  const now = new Date().toISOString();
  const statements: D1PreparedStatement[] = [];
  for (const article of articles) {
    const categories = classify(article.title, article.summary);
    statements.push(env.DB.prepare(
      `INSERT INTO articles (id, title, link, published_at, summary, categories_json, source, first_seen_at, archived_at)
       VALUES (?, ?, ?, ?, ?, ?, 'VOA中文', ?, ?)
       ON CONFLICT(id) DO UPDATE SET
         title = excluded.title,
         published_at = CASE WHEN excluded.published_at <> '' THEN excluded.published_at ELSE articles.published_at END,
         summary = CASE WHEN excluded.summary <> '' THEN excluded.summary ELSE articles.summary END,
         categories_json = excluded.categories_json,
         archived_at = excluded.archived_at`
    ).bind(article.id, article.title, article.link, article.publishedAt, article.summary,
      JSON.stringify(categories), now, now));
    statements.push(env.DB.prepare("DELETE FROM article_categories WHERE article_id = ?").bind(article.id));
    for (const category of categories) {
      statements.push(env.DB.prepare(
        "INSERT OR IGNORE INTO article_categories (article_id, category) VALUES (?, ?)"
      ).bind(article.id, category));
    }
  }
  for (let i = 0; i < statements.length; i += 80) {
    await env.DB.batch(statements.slice(i, i + 80));
  }
}

function parseRss(xml: string): Article[] {
  const entries = [...xml.matchAll(/<(item|entry)\b[^>]*>([\s\S]*?)<\/\1>/gi)];
  const articles: Article[] = [];
  for (const entry of entries) {
    const block = entry[2];
    const title = cleanXml(readTag(block, ["title"]));
    const link = cleanXml(readTag(block, ["link"]) || readAttr(block, "link", "href"));
    const publishedAt = cleanXml(readTag(block, ["pubDate", "published", "updated", "dc:date"]));
    const summary = cleanXml(readTag(block, ["description", "summary", "content:encoded", "content"])).slice(0, 1200);
    if (!title || !isValidVoaUrl(link)) continue;
    const id = readTag(block, ["guid", "id"]).trim() || link;
    articles.push({ id: stableId(id), title, link, publishedAt, summary, categories: classify(title, summary) });
  }
  return articles;
}

function readTag(xml: string, names: string[]): string {
  for (const name of names) {
    const escaped = name.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
    const match = xml.match(new RegExp(`<${escaped}\\b[^>]*>([\\s\\S]*?)<\\/${escaped}\\s*>`, "i"));
    if (match) return match[1].replace(/^<!\[CDATA\[|\]\]>$/g, "").trim();
  }
  return "";
}

function readAttr(xml: string, tag: string, attr: string): string {
  const match = xml.match(new RegExp(`<${tag}\\b[^>]*\\b${attr}=["']([^"']+)["'][^>]*\\/?\\s*>`, "i"));
  return match?.[1] ?? "";
}

function cleanXml(value: string): string {
  return decodeEntities(value.replace(/<[^>]*>/g, " ").replace(/\s+/g, " ").trim());
}

function decodeEntities(value: string): string {
  return value.replace(/&amp;/g, "&").replace(/&lt;/g, "<").replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"').replace(/&#39;|&apos;/g, "'").replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n)));
}

function isValidVoaUrl(value: string): boolean {
  try {
    const url = new URL(value);
    return url.protocol === "https:" && (url.hostname === "voachinese.com" || url.hostname.endsWith(".voachinese.com"));
  } catch { return false; }
}

function stableId(value: string): string {
  let hash = 2166136261;
  for (let i = 0; i < value.length; i++) hash = Math.imul(hash ^ value.charCodeAt(i), 16777619);
  return (hash >>> 0).toString(16);
}

function classify(title: string, summary: string): string[] {
  const text = `${title} ${summary}`.toLowerCase();
  const result = new Set<string>();
  const has = (...terms: string[]) => terms.some(term => text.includes(term));
  const controversial = has("六四事件", "六四天安门", "六四屠杀", "八九民运", "天安门镇压", "1989年天安门");
  if (controversial) result.add("历史争议事件");
  else if (has("历史", "史料", "历史档案", "二战", "冷战史")) result.add("历史");

  const war = has("入侵", "侵略", "战争", "战事", "战场", "空袭", "导弹袭击", "军事行动", "武装冲突", "invasion", "war", "airstrike");
  if (war) result.add("军事与安全");
  if (has("入侵", "侵略", "战争罪", "反人类罪", "国际刑事法院", "国际法院", "逮捕令", "司法调查", "起诉", "审判", "判决", "法院", "国际法", "war crime", "trial", "court")) result.add("司法");
  if (!controversial && has("总统", "总理", "政府", "政策", "政策文件", "政党", "选举", "大选", "议会", "国会", "政治", "白宫", "president", "government policy", "election", "parliament")) result.add("政治");
  if (has("外交", "外交部", "峰会", "双边关系", "国际谈判", "大使", "联合国安理会", "制裁", "diplomatic", "summit", "sanctions")) result.add("国际关系");
  if (has("经济", "金融", "通货膨胀", "通胀", "利率", "央行", "股市", "贸易", "关税", "出口", "经济增长", "economy", "inflation", "tariff")) result.add("经济与金融");
  if (has("人工智能", "芯片", "半导体", "科技", "网络安全", "软件", "机器人", "航天", "ai", "technology")) result.add("科技与产业");
  if (has("民众", "社会", "抗议", "示威", "罢工", "移民", "难民", "住房", "贫困", "人口", "protest", "immigration", "refugees")) result.add("社会与民生");
  if (has("气候变化", "全球变暖", "环境", "污染", "碳排放", "极端天气", "climate change", "pollution")) result.add("环境与气候");
  if (has("疫情", "病毒", "疾病", "医疗", "医院", "疫苗", "公共卫生", "健康", "pandemic", "virus", "vaccine", "hospital")) result.add("健康与医学");
  if (has("学校", "大学", "教育", "学生", "教师", "电影", "音乐", "艺术", "文化", "奥运", "世界杯", "足球", "篮球", "体育", "education", "university", "film", "culture", "olympics")) result.add("教育、文化与体育");
  if (!result.size) result.add("待判定");
  return [...result];
}

function corsHeaders(): HeadersInit {
  return { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Methods": "GET, OPTIONS", "Access-Control-Allow-Headers": "Content-Type" };
}

function json(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), { status, headers: { "Content-Type": "application/json; charset=utf-8", ...corsHeaders() } });
}
