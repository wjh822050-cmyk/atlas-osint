package com.atlasosint.app

internal enum class NewsFeedType {
    RSS_ATOM,
    TAIWAN_MND_PLA_HTML,
    TAIWAN_PORT_XML,
    TAIWAN_CABLE_HTML,
    TAIWAN_ENERGY_CSV,
    TAIWAN_ENERGY_SUPPLY_CSV,
    TAIWAN_PORT_STATS_CSV,
    TAIWAN_CARGO_STATS_CSV
}

internal data class NewsFeed(
    val name: String,
    val url: String,
    val category: String,
    val type: NewsFeedType = NewsFeedType.RSS_ATOM,
    val keywords: List<String> = emptyList()
)

internal object NewsFeedCatalog {
    val feeds: List<NewsFeed> = listOf(
        // 台湾国防部：每日解放军台海周边海空域动态，第一页及近两页历史记录。
        NewsFeed("台湾国防部｜台海周边海空域动态", "https://www.mnd.gov.tw/news/plaactlist", "解放军军机与舰艇活动", NewsFeedType.TAIWAN_MND_PLA_HTML),
        NewsFeed("台湾国防部｜台海周边海空域动态（历史第2页）", "https://www.mnd.gov.tw/news/plaactlist/2", "解放军军机与舰艇活动", NewsFeedType.TAIWAN_MND_PLA_HTML),
        NewsFeed("台湾国防部｜台海周边海空域动态（历史第3页）", "https://www.mnd.gov.tw/news/plaactlist/3", "解放军军机与舰艇活动", NewsFeedType.TAIWAN_MND_PLA_HTML),

        // 台湾海巡与外交部门：官方执法记录、灰色地带活动和外交回应。
        NewsFeed("台湾海巡署｜海巡新闻", "https://www.cga.gov.tw/GipOpen/wSite/rss?ctNode=2057&mp=9995", "海警、海上执法与灰色地带", keywords = listOf("海巡", "海警", "中國", "中国", "臺海", "台海", "東部", "东部", "船", "海域", "漁船", "渔船", "執法", "执法", "艦艇", "舰艇", "航行")),
        NewsFeed("台湾外交部｜新闻稿", "https://en.mofa.gov.tw/OpenData.aspx?SN=3273AA376FB01416", "台湾外交政策与国际回应", keywords = listOf("Taiwan", "China", "Chinese", "Taiwan Strait", "East China Sea", "Indo-Pacific", "United States", "Japan", "Philippines", "coast guard", "gray-zone", "EEZ")),
        NewsFeed("台湾外交部｜声明与回应", "https://en.mofa.gov.tw/OpenData.aspx?SN=E57623EED610E7DF", "两岸政策与国际外交", keywords = listOf("Taiwan", "China", "Chinese", "Taiwan Strait", "East China Sea", "Indo-Pacific", "United States", "Japan", "Philippines", "military", "security", "semiconductor")),

        // 周边国家军事动态与海上安全研究。
        NewsFeed("日本防卫省｜网站更新", "https://www.mod.go.jp/j/rss/update.xml", "日本防务与西南诸岛态势", keywords = listOf("中国", "台湾", "南西", "海上", "航空", "ミサイル", "演習", "尖閣", "東シナ海", "太平洋", "日米", "フィリピン")),
        NewsFeed("日本防卫省｜新闻发布资料", "https://www.mod.go.jp/j/rss/news.xml", "日本防务政策与军事活动", keywords = listOf("中国", "台湾", "南西", "海上", "航空", "ミサイル", "演習", "尖閣", "東シナ海", "太平洋", "日米", "フィリピン")),
        NewsFeed("USNI News｜美国海军与海上安全", "https://news.usni.org/feed", "美国军事部署与海上安全", keywords = listOf("Taiwan", "China", "Indo-Pacific", "Pacific", "Japan", "Philippines", "South China Sea", "carrier", "submarine", "warship", "missile", "Navy", "Marines", "exercise")),
        NewsFeed("CSIS AMTI｜亚洲海事透明倡议", "https://amti.csis.org/feed/", "海上态势、海警与区域争端", keywords = listOf("Taiwan", "China", "East China Sea", "South China Sea", "Philippines", "Japan", "Taiwan Strait", "maritime", "coast guard", "fishing", "ship", "security")),
        NewsFeed("The Diplomat｜亚太安全与政治", "https://thediplomat.com/feed/", "区域外交、军事与经济背景", keywords = listOf("Taiwan", "China", "Taiwan Strait", "cross-strait", "Indo-Pacific", "PLA", "Philippines", "Japan", "South China Sea", "military", "defense", "defence", "security", "semiconductor")),
        NewsFeed("BBC｜亚洲新闻", "https://feeds.bbci.co.uk/news/world/asia/rss.xml", "区域新闻与外交背景", keywords = listOf("Taiwan", "China", "Taiwan Strait", "South China Sea", "Japan", "Philippines", "Indo-Pacific", "military", "navy", "defence", "defense", "missile", "cyber", "semiconductor")),
        NewsFeed("CNA｜新加坡亚洲与国际新闻", "https://www.channelnewsasia.com/rssfeeds/8395986", "东南亚、区域外交与供应链", keywords = listOf("Taiwan", "China", "Taiwan Strait", "South China Sea", "Japan", "Philippines", "United States", "military", "defence", "defense", "semiconductor", "cyber", "strait")),
        NewsFeed("Radio Free Asia｜英文新闻", "https://rfa.org/english/rss2.xml", "中国政策、台湾与区域政治", keywords = listOf("Taiwan", "China", "Taiwan Strait", "Beijing", "PLA", "military", "South China Sea", "Japan", "Philippines", "Indo-Pacific", "semiconductor", "cyber")),

        // 网络安全：台湾本地情资与关键基础设施漏洞。
        NewsFeed("CISA｜全部网络安全通报", "https://www.cisa.gov/cybersecurity-advisories/all.xml", "全球网络威胁与关键基础设施", keywords = listOf("industrial", "energy", "power", "telecom", "network", "ICS", "OT", "SCADA", "ransomware", "critical infrastructure", "satellite", "port", "transport", "VPN", "router")),
        NewsFeed("CISA｜工业控制系统通报", "https://www.cisa.gov/cybersecurity-advisories/ics-advisories.xml", "工业控制系统与关键设施网络风险"),
        NewsFeed("TWCERT/CC｜台湾资安新闻", "https://www.twcert.org.tw/tw/rss-104-1.xml", "台湾网络攻击与信息安全"),
        NewsFeed("TWCERT/CC｜台湾漏洞公告", "https://www.twcert.org.tw/tw/rss-132-1.xml", "台湾软件漏洞与基础设施风险"),

        // 台湾东部港口实时公开数据。此接口是港口进出记录，不是完整AIS航迹。
        NewsFeed("台湾港务公司｜花莲港船舶实际进港", "https://tpnet.twport.com.tw/IFAWeb/Reports/OpenData/GetOpenData?port=HUN&type=6", "港口船舶动态", NewsFeedType.TAIWAN_PORT_XML),
        NewsFeed("台湾港务公司｜花莲港船舶实际出港", "https://tpnet.twport.com.tw/IFAWeb/Reports/OpenData/GetOpenData?port=HUN&type=7", "港口船舶动态", NewsFeedType.TAIWAN_PORT_XML),
        NewsFeed("台湾港务公司｜基隆港船舶实际进港", "https://tpnet.twport.com.tw/IFAWeb/Reports/OpenData/GetOpenData?port=KEL&type=6", "港口船舶动态", NewsFeedType.TAIWAN_PORT_XML),
        NewsFeed("台湾港务公司｜基隆港船舶实际出港", "https://tpnet.twport.com.tw/IFAWeb/Reports/OpenData/GetOpenData?port=KEL&type=7", "港口船舶动态", NewsFeedType.TAIWAN_PORT_XML),
        NewsFeed("台湾港务公司｜基隆港非作业船舶最新动态", "https://tpnet.twport.com.tw/IFAWeb/Reports/OpenData/GetOpenData?port=KEL&type=3", "港口船舶动态", NewsFeedType.TAIWAN_PORT_XML),
        NewsFeed("台湾港务公司｜台中港船舶实际进港", "https://tpnet.twport.com.tw/IFAWeb/Reports/OpenData/GetOpenData?port=TXG&type=6", "港口船舶动态", NewsFeedType.TAIWAN_PORT_XML),
        NewsFeed("台湾港务公司｜台中港船舶实际出港", "https://tpnet.twport.com.tw/IFAWeb/Reports/OpenData/GetOpenData?port=TXG&type=7", "港口船舶动态", NewsFeedType.TAIWAN_PORT_XML),
        NewsFeed("台湾港务公司｜高雄港船舶实际进港", "https://tpnet.twport.com.tw/IFAWeb/Reports/OpenData/GetOpenData?port=KHH&type=6", "港口船舶动态", NewsFeedType.TAIWAN_PORT_XML),
        NewsFeed("台湾港务公司｜高雄港船舶实际出港", "https://tpnet.twport.com.tw/IFAWeb/Reports/OpenData/GetOpenData?port=KHH&type=7", "港口船舶动态", NewsFeedType.TAIWAN_PORT_XML),

        // 台湾数位发展部：官方海缆故障清单，含障碍日期、地点、替代路由及预计修复日期。
        NewsFeed("台湾数位发展部｜海底电缆故障状况", "https://moda.gov.tw/major-policies/subseacable/fault/1749", "海底电缆与通信韧性", NewsFeedType.TAIWAN_CABLE_HTML),

        // 台湾能源署：天然气月度供需CSV；这是供需统计，不是实时库存天数。
        NewsFeed("台湾能源署｜天然气月度供需统计", "https://www.moeaea.gov.tw/ECW/populace/opendata/wHandOpenData_File.ashx?set_id=135", "能源供应与天然气依赖", NewsFeedType.TAIWAN_ENERGY_CSV),

        NewsFeed("台湾能源署｜煤炭、石油与LNG月度供给", "https://www.moeaea.gov.tw/ECW/populace/opendata/wHandOpenData_File.ashx?set_id=27", "能源进口与燃料结构", NewsFeedType.TAIWAN_ENERGY_SUPPLY_CSV),

        // 官方民生示警 CAP/Atom：涵盖防空、疏散、地震、海啸、台风、洪水、交通、通讯、电力、供水、火灾、疫情及辐射等。
        NewsFeed("台湾国家灾害防救科技中心｜全国即时灾害与基础设施示警", "https://cbs.tw/files/rssatomfeed.xml", "灾害、民防与关键基础设施", keywords = listOf("防空", "疏散", "地震", "海嘯", "海啸", "颱風", "台风", "淹水", "水庫", "水库", "道路", "鐵路", "铁路", "停電", "停电", "停水", "通訊", "通讯", "行動電話", "行动电话", "火災", "火灾", "疫情", "輻射", "辐射", "高溫", "高温", "Taiwan", "air raid", "evacuation", "earthquake", "typhoon", "flood", "power outage", "telecom")),
        
        // 台湾公共卫生：疾病通报、卫生机关通知、疾病信息与澄清。
        NewsFeed("台湾疾病管制署｜新闻稿", "https://www.cdc.gov.tw/RSS/RssXml/Hh094B49-DRwe2RR4eFfrQ?type=1", "公共卫生与传染病风险"),
        NewsFeed("台湾疾病管制署｜致医界通函", "https://www.cdc.gov.tw/RSS/RssXml/khD5i5xbqmYc8zCDhJimNg?type=1", "医疗系统与传染病应变"),
        NewsFeed("台湾疾病管制署｜传染病信息", "https://www.cdc.gov.tw/RSS/RssXml/M8GG46VTKYT2o1VJTKvl7A?type=2", "公共卫生与传染病风险"),
        NewsFeed("台湾疾病管制署｜澄清专栏", "https://www.cdc.gov.tw/RSS/RssXml/VYgwM0EtOqAhCmd0iJrhfg?type=4", "公共卫生信息核验"),

        // 国际与周边安全、外交、经济、贸易及军事公开信息。
        NewsFeed("台湾海巡署｜海巡与海上执法新闻（补充频道）", "https://www.cga.gov.tw/GipOpen/wSite/rss?ctNode=650&mp=999", "海警、海上执法与灰色地带"),
        NewsFeed("美国国防部｜新闻发布", "https://www.war.gov/DesktopModules/ArticleCS/RSS.ashx?ContentType=1&Site=945&max=10", "美国军事政策与部署", keywords = listOf("Taiwan", "China", "Indo-Pacific", "Pacific", "Japan", "Philippines", "South China Sea", "carrier", "submarine", "Navy", "missile", "exercise", "deterrence")),
        NewsFeed("美国国防部｜军事新闻", "https://www.war.gov/DesktopModules/ArticleCS/RSS.ashx?ContentType=2&Site=945&max=10", "美国军事活动与区域部署", keywords = listOf("Taiwan", "China", "Indo-Pacific", "Pacific", "Japan", "Philippines", "South China Sea", "carrier", "submarine", "Navy", "missile", "exercise", "deterrence")),
        NewsFeed("美国国防部｜安全通报与政策", "https://www.war.gov/DesktopModules/ArticleCS/RSS.ashx?ContentType=9&Site=945&max=10", "美国防务政策与安全声明", keywords = listOf("Taiwan", "China", "Indo-Pacific", "Pacific", "Japan", "Philippines", "South China Sea", "security", "defense", "deterrence")),
        NewsFeed("日本防卫省周边安全动态｜官方公开报道索引", "https://news.google.com/rss/search?q=site%3Amod.go.jp+Taiwan+OR+China+OR+Indo-Pacific&hl=en-US&gl=US&ceid=US%3Aen", "日本军事部署与区域安全"),
        NewsFeed("菲律宾国防与外交｜官方公开报道索引", "https://news.google.com/rss/search?q=site%3Adnd.gov.ph+OR+site%3Adfa.gov.ph+Taiwan+OR+China+OR+South+China+Sea&hl=en-US&gl=US&ceid=US%3Aen", "菲律宾防务、外交与基地合作"),
        NewsFeed("中国国防部与台办｜官方公开报道索引", "https://news.google.com/rss/search?q=site%3Amod.gov.cn+OR+site%3Agwytb.gov.cn+Taiwan+OR+台海+OR+台湾&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans", "中国军事政策与对台政策"),
        NewsFeed("中国外交部｜涉台外交公开报道索引", "https://news.google.com/rss/search?q=site%3Afmprc.gov.cn+Taiwan+OR+台海+OR+台湾&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans", "中国外交政策与国际回应"),
        NewsFeed("中国商务部｜涉台贸易与制裁公开报道索引", "https://news.google.com/rss/search?q=site%3Amofcom.gov.cn+Taiwan+OR+台湾+OR+两岸+贸易&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans", "贸易限制、制裁与供应链政策"),
        NewsFeed("新华社｜国际新闻", "https://www.xinhuanet.com/english/rss/worldrss.xml", "中国官方叙事与国际新闻", keywords = listOf("Taiwan", "China", "Taiwan Strait", "Indo-Pacific", "Japan", "Philippines", "United States", "South China Sea", "military", "semiconductor")),
        NewsFeed("Reuters｜台海与中国报道（Google News索引）", "https://news.google.com/rss/search?q=site%3Areuters.com+Taiwan+OR+Taiwan+Strait+OR+China+military&hl=en-US&gl=US&ceid=US%3Aen", "国际新闻与独立交叉核验"),
        NewsFeed("Associated Press｜台海与中国报道（Google News索引）", "https://news.google.com/rss/search?q=site%3Aapnews.com+Taiwan+OR+Taiwan+Strait+OR+China+military&hl=en-US&gl=US&ceid=US%3Aen", "国际新闻与独立交叉核验"),
        NewsFeed("Lowy Institute｜印太战略与区域安全", "https://www.lowyinstitute.org/the-interpreter/rss.xml", "印太战略、外交与区域经济", keywords = listOf("Taiwan", "China", "Taiwan Strait", "Indo-Pacific", "Japan", "Philippines", "United States", "South China Sea", "military", "semiconductor", "security")),
        NewsFeed("WTO｜国际贸易与供应链", "https://www.wto.org/library/rss/latest_news_e.xml", "国际贸易、出口管制与供应链", keywords = listOf("Taiwan", "China", "semiconductor", "electronics", "export", "trade", "supply chain", "shipping", "tariff")),
        NewsFeed("联合国新闻｜亚太地区", "https://news.un.org/feed/subscribe/en/news/region/asia-pacific/feed/rss.xml", "国际组织、区域外交与人道议题", keywords = listOf("Taiwan", "China", "Indo-Pacific", "Japan", "Philippines", "South China Sea", "security", "trade", "humanitarian")),
        NewsFeed("USGS｜台湾周边地震与海啸地质活动", "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/all_day.atom", "地震、海啸与地质灾害", keywords = listOf("Taiwan", "Hualien", "Taitung", "Taipei", "Yilan", "Keelung", "Ryukyu", "Okinawa", "Philippine Sea", "Luzon")),
        NewsFeed("台海｜金融市场、汇率、债券与保险风险", "https://news.google.com/rss/search?q=Taiwan+TAIEX+TWD+currency+bond+stock+market+insurance+risk&hl=en-US&gl=US&ceid=US%3Aen", "金融市场与战争风险"),
        NewsFeed("台海｜贸易、出口管制与全球供应链", "https://news.google.com/rss/search?q=Taiwan+China+trade+exports+imports+export+controls+supply+chain+semiconductor+shipping&hl=en-US&gl=US&ceid=US%3Aen", "贸易、制裁与供应链"),
        NewsFeed("台海｜能源、电网、水资源与关键设施", "https://news.google.com/rss/search?q=Taiwan+LNG+natural+gas+electricity+power+grid+water+reservoir+undersea+cable+telecom+port+airport&hl=en-US&gl=US&ceid=US%3Aen", "能源与关键基础设施"),
        NewsFeed("台海｜半导体、先进制造与科技产业", "https://news.google.com/rss/search?q=Taiwan+TSMC+semiconductor+chip+foundry+advanced+packaging+electronics+export&hl=en-US&gl=US&ceid=US%3Aen", "半导体与科技产业"),
        NewsFeed("台海｜网络攻击、网络间谍与信息操纵", "https://news.google.com/rss/search?q=Taiwan+cyberattack+ransomware+espionage+disinformation+influence+operation+critical+infrastructure&hl=en-US&gl=US&ceid=US%3Aen", "网络安全与信息行动"),
        NewsFeed("台海｜法律、制裁、出口管制与政策变化", "https://news.google.com/rss/search?q=Taiwan+China+sanctions+export+controls+legislation+court+law+policy&hl=en-US&gl=US&ceid=US%3Aen", "法律、制裁与政策"),
        NewsFeed("台海｜选举、民意、社会动员与民防", "https://news.google.com/rss/search?q=Taiwan+poll+public+opinion+election+reserve+mobilization+civil+defense+protest&hl=en-US&gl=US&ceid=US%3Aen", "社会、民意与动员"),
        NewsFeed("台海｜解放军、海警与海上灰色地带活动", "https://news.google.com/rss/search?q=PLA+Taiwan+Strait+military+exercise+aircraft+naval+vessels+China+coast+guard+maritime+militia&hl=en-US&gl=US&ceid=US%3Aen", "解放军、海警与灰色地带"),
        NewsFeed("台海｜美日菲澳与区域盟友政策及军事动态", "https://news.google.com/rss/search?q=Taiwan+Strait+United+States+Japan+Philippines+Australia+defense+military+exercise+security&hl=en-US&gl=US&ceid=US%3Aen", "周边国家军事与外交"),
        NewsFeed("台海｜卫星、遥感、地理空间与海洋观测", "https://news.google.com/rss/search?q=Taiwan+Strait+satellite+imagery+remote+sensing+geospatial+maritime+observation&hl=en-US&gl=US&ceid=US%3Aen", "卫星、地理空间与海洋环境"),

        // 台湾港口历史统计：官方 CSV，覆盖全台国际商港船舶艘次、吨位及货运量。
        NewsFeed("台湾港务公司｜各国际商港船舶艘次与总吨位（月度）", "https://www.twport.com.tw/fapi/opendata?id=13869", "港口吞吐与海运趋势", NewsFeedType.TAIWAN_PORT_STATS_CSV),
        NewsFeed("台湾港务公司｜各国际商港货运量（月度）", "https://www.twport.com.tw/fapi/opendata?id=13874", "港口吞吐与贸易物流", NewsFeedType.TAIWAN_CARGO_STATS_CSV)
    )
}
