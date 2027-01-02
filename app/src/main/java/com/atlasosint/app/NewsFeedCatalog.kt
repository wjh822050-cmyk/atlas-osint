package com.atlasosint.app

internal enum class NewsFeedType {
    RSS_ATOM,
    TAIWAN_MND_PLA_HTML,
    TAIWAN_PORT_XML,
    TAIWAN_CABLE_HTML,
    TAIWAN_ENERGY_CSV,
    TAIWAN_ENERGY_SUPPLY_CSV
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
        NewsFeed("台湾能源署｜煤炭、石油与LNG月度供给", "https://www.moeaea.gov.tw/ECW/populace/opendata/wHandOpenData_File.ashx?set_id=27", "能源进口与燃料结构", NewsFeedType.TAIWAN_ENERGY_SUPPLY_CSV)
    )
}
