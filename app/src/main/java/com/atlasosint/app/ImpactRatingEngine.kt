package com.atlasosint.app

import java.text.Normalizer
import java.util.Locale
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.math.roundToInt

/**
 * Fully local, sample-calibrated impact rating.
 *
 * The reference headlines and their human-assigned levels are the only rating
 * calibration data. Every article is scored independently against the complete
 * reference set using its own title, summary and available body text.
 *
 * This is lexical similarity, not semantic reasoning. As the user supplies more
 * reviewed examples, append them to REFERENCES; never add topic-specific rules
 * or hard-coded production answers for individual incoming articles.
 */
internal object ImpactRatingEngine {
    internal data class Reference(val title: String, val level: Int, val reviewed: Boolean = true)

    internal data class Candidate(
        val title: String,
        val originalTitle: String,
        val sourceUrl: String,
        val level: Int
    )

    // User-approved level-one sample batch. Kept in the calibration database,
    // but not activated until the other levels are populated to avoid one-class bias.
    internal val LEVEL_ONE_CANDIDATES = listOf(
        Candidate(
            "Orchard Park居民庆祝100岁生日",
            "OP resident celebrates 100th birthday",
            "https://www.beenews.com/orchard_park_bee/news/op-resident-celebrates-100th-birthday/article_3d625656-f2e3-42d9-be3c-745f24f1ffdf.html",
            1
        ),
        Candidate(
            "Nippenose Valley居民庆祝100岁生日",
            "Nippenose Valley Village resident celebrates 100th birthday",
            "https://www.sungazette.com/life/lifestyle-news/2026/08/nippenose-valley-village-resident-celebrates-100th-birthday/",
            1
        ),
        Candidate(
            "Flagler County居民庆祝100岁生日",
            "Flagler County resident celebrates 100th birthday",
            "https://www.observerlocalnews.com/article/flagler-county-resident-celebrates-100th-birthday",
            1
        ),
        Candidate(
            "Charleston居民庆祝100岁生日",
            "Charleston resident celebrates 100th birthday",
            "https://www.wowktv.com/video/charleston-resident-celebrates-100th-birthday/9729992/",
            1
        ),
        Candidate(
            "Lawrenceville长期居民庆祝100岁生日",
            "Lifelong Lawrenceville Resident Celebrates 100th Birthday",
            "https://lvpgh.com/marge-westwood-100/",
            1
        ),
        Candidate(
            "Wysox居民庆祝90岁生日",
            "Wysox resident celebrates 90th birthday",
            "https://www.thedailyreview.com/news/local/wysox-resident-celebrates-90th-birthday/image_48f167d5-2383-50e2-a15c-8baa0344988c.html",
            1
        ),
        Candidate(
            "Nevada City长期居民庆祝90岁生日",
            "Longtime resident celebrates 90th birthday",
            "https://www.theunion.com/news/local-news/longtime-resident-celebrates-90th-birthday/article_aa558961-59a8-552e-b717-55ac16caf765.html",
            1
        ),
        Candidate(
            "San Fernando居民庆祝95岁生日",
            "Local Resident Celebrates 95th Birthday",
            "https://sanfernandosun.com/2024/03/20/local-resident-celebrates-95th-birthday/",
            1
        ),
        Candidate(
            "学生赢得Myrtle Beach高尔夫主题绘画比赛",
            "Keith Barrieault, AAST student, wins golf art contest",
            "https://www.myhorrynews.com/news/local-student-wins-art-contest-celebrating-100-year-celebration-of-golf-in-myrtle-beach/article_9f0a2946-3fd8-468b-b71b-b08649797485.html",
            1
        ),
        Candidate(
            "Schuylerville花园俱乐部公布2026年花展结果",
            "Results From the 2026 Schuylerville Garden Club Flower Show",
            "https://saratogatodaynewspaper.com/results-from-the-2026-schuylerville-garden-club-flower-show/",
            1
        ),
        Candidate(
            "Wilmington花园俱乐部公布花展获奖者",
            "WGC names Flower Show winners",
            "https://www.wnewsj.com/2018/07/09/wgc-names-flower-show-winners/",
            1
        ),
        Candidate(
            "社区拼布展览获得成功",
            "Quilting exhibit huge success",
            "https://www.columbiavalleypioneer.com/quilting-exhibit-huge-success/",
            1
        ),
        Candidate(
            "Mishawaka居民Elsie DeMeulenaere庆祝100岁生日",
            "Local centenarian celebrates 100th birthday",
            "https://www.abc57.com/news/local-centenarian-celebrates-100th-birthday",
            1
        ),
        Candidate(
            "Melksham居民Audrey Barber庆祝100岁生日",
            "Local resident celebrates 100th birthday",
            "https://melkshamnews.com/local-resident-celebrates-100th-birthday/",
            1
        ),
        Candidate(
            "Port Charlotte学生Madison Davis赢得绘画比赛",
            "Madison Davis wins student art contest",
            "https://ufdcimages.uflib.ufl.edu/AA/00/06/85/31/00142/11-07-2019.pdf#page=22",
            1
        ),
        Candidate(
            "La Conner学生Halley Oh获得艺术奖",
            "Oh so good: Student wins art award",
            "https://www.laconnerweeklynews.com/story/2024/03/20/news/oh-so-good-student-wins-art-award/10267.html",
            1
        ),
        Candidate(
            "Southwood学生赢得Earth Day绘画比赛",
            "Southwood Middle School student wins Earth Day art contest",
            "https://communitynewspapers.com/palmetto-bay-news/southwood-middle-school-student-wins-villages-earth-day-art-contest/",
            1
        ),
        Candidate(
            "Bonsack学生赢得州级艺术比赛",
            "Bonsack student wins statewide Water Is Life art contest",
            "https://vintonmessenger.com/bonsack-student-wins-statewide-water-is-life-art-contest/",
            1
        ),
        Candidate(
            "New Haven居民Verna Mayer庆祝100岁生日",
            "New Haven resident celebrates 100th birthday on Christmas",
            "https://www.cbsnews.com/amp/detroit/news/new-haven-resident-celebrates-100th-birthday-on-christmas/",
            1
        ),
        Candidate(
            "Woodbridge花园俱乐部成员获得花展奖项",
            "Garden club members receive awards",
            "https://www.woodbridgetownnews.com/news/garden-club-members-receive-awards",
            1
        ),
        Candidate(
            "巴特朗根萨尔察市中心设置小精灵村",
            "Bad Langensalza opens Wichteldorf in city center",
            "https://germany.laenderblick.news/bad-langensalza-eroffnet-wichteldorf-in-der-innenstadt/",
            1
        ),
        Candidate(
            "Unna图书馆举办绘本放映活动",
            "Bilderbuchkino mit Leseschnecke Willma",
            "https://kultur-in-unna.de/veranstaltung/bilderbuchkino-mit-leseschnecke-willma/2026-12-16",
            1
        ),
        Candidate(
            "Ladenburg图书馆举办儿童故事时间",
            "Children's story time at Ladenburg library",
            "https://ladenburg.de/de/Aktuelles/Veranstaltungskalender/Veranstaltung?id=4310&item=eventDate&view=publish",
            1
        ),
        Candidate(
            "Betzdorf图书馆举办亲子活动",
            "Gemeinsam spielen, singen und entdecken: Krabbeltreff",
            "https://bg-aktuell.de/event/gemeinsam-spielen-singen-und-entdecken-krabbeltreff-in-der-stadtbuecherei-betzdorf",
            1
        ),
        Candidate(
            "Düsseldorf Flingern举办儿童手工活动",
            "Kreativer Bastelspaß in Flingern",
            "https://duesseldorf.de/stadtbuechereien/veranstaltungen/kinderveranstaltungen/kinderveranstaltungdetails/newsdetail/16122026-kreativer-bastelspass-in-flingern",
            1
        ),
        Candidate(
            "Unterhaching高中生组织图书馆手工活动",
            "Students organize library craft event",
            "https://unterhaching.de/veranstaltungen/veranstaltung?id=2723&item=eventDate&view=publish",
            1
        ),
        Candidate(
            "Lions Club向14家幼儿园捐赠儿童图书",
            "Lions Club equips kindergartens with book boxes",
            "https://kreiszeitung-wochenblatt.de/oldendorf-himmelpforten/c-panorama/lions-club-elbe-oste-stattet-kindergarten-mit-buecherkisten-aus_a432048",
            1
        ),
        Candidate(
            "Kostheim社区图书馆短暂恢复开放",
            "Kostheim library reopens after weeks-long closure",
            "https://allgemeine-zeitung.de/lokales/wiesbaden/kostheim/nach-wochenlanger-schliessung-buecherei-oeffnet-wieder-7287353",
            1
        ),
        Candidate(
            "Albert学校学生收到赠送图书",
            "Donated books for all children at Albert School",
            "https://badische-zeitung.de/spender-ermoeglicht-buchgeschenke-fuer-alle-kinder-der-albert-schule-in-ihringen",
            1
        ),
        Candidate(
            "Göttingen儿童图书馆举办圣诞阅读和寻宝活动",
            "Reading and scavenger hunt at Göttingen children's library",
            "https://hna.de/lokales/goettingen/goettingen-ort28741/goettinger-kinderbibliothek-laedt-zu-vorlesen-und-schnitzeljagd-im-advent-94620523.html",
            1
        ),
        Candidate(
            "Neu Wulmstorf图书馆举办儿童音频玩偶交换日",
            "Tonie figure swap at Neu Wulmstorf library",
            "https://bartertimes.com/news/neu-wulmstorf-library-tonie-figure-swap",
            1
        ),
        Candidate(
            "Hittfeld小学生装饰市政厅圣诞树",
            "Hittfeld first-graders decorate town hall Christmas tree",
            "https://seevetal.de/portal/meldungen/otter-seehunde-sterne-und-capybaras-am-rathausbaum-erstklaessler-laeuten-advent-in-hittfeld-ein-910012115-20200.html",
            1
        ),
        Candidate(
            "Elisabeth-Langgässer学校制作环保圣诞装饰",
            "Sustainable Christmas decorations at Elisabeth-Langgässer-Gymnasium",
            "https://allgemeine-zeitung.de/lokales/alzey/nachhaltiges-weihnachtsglueck-am-elli-7172389",
            1
        ),
        Candidate(
            "Raubach学龄前儿童装饰地方行政大楼",
            "Raubach preschool children bring Christmas decorations to district administration",
            "https://nr-kurier.de/artikel/179013-raubacher-vorschulkinder-bringen-weihnachtsglanz-in-die-kreisverwaltung",
            1
        ),
        Candidate(
            "Riedstadt市政厅变成儿童制作的圣诞日历",
            "Riedstadt town hall becomes Advent calendar",
            "https://da.news/en/riedstadt-town-hall-advent-calendar-2026",
            1
        ),
        Candidate(
            "Croxton村居民共同制作社区食谱书",
            "Vale of Belvoir village creates community cookbook",
            "https://meltontimes.co.uk/your-world/vale-of-belvoir-village-creates-community-cookbook-to-support-historic-primary-school-9507890",
            1
        ),
        Candidate(
            "People's Art Club举办社区艺术开放活动",
            "People's Art Club community drop-in",
            "https://prsc.org.uk/event/peoples-art-club-community-drop-in/2026-12-15",
            1
        ),
        Candidate(
            "Brasshouse艺术俱乐部举办创作活动",
            "Brasshouse Art Club",
            "https://nsdt.org.uk/event/brasshouse-art-club/2026-12-15",
            1
        ),
        Candidate(
            "Great Salkeld村民开展圣诞贺卡投递",
            "Great Salkeld village Christmas card delivery",
            "https://greatsalkeld.org.uk/mc-events/village-xmas-card-delivery-6",
            1
        ),
        Candidate(
            "Harrogate小学生制作欢迎主题马赛克",
            "Harrogate pupils create visitor welcome mosaic",
            "https://yourharrogate.co.uk/local-news/harrogate/harrogate-pupils-create-stunning-mosaic-to-welcome-visitors",
            1
        ),
        Candidate(
            "Maryport学生赢得善意主题比赛",
            "Maryport pupils win kindness competition",
            "https://timesandstar.co.uk/news/26822674.maryport-pupils-win-kindness-competition-christmas-party",
            1
        ),
        Candidate(
            "Flimby学生为火车站制作圣诞装饰",
            "Flimby pupils create Christmas banner for railway station",
            "https://timesandstar.co.uk/news/26757353.flimby-pupils-create-christmas-banner-railway-station",
            1
        ),
        Candidate(
            "Great Whelnetham学校举办戏剧节目封面设计比赛",
            "Great Whelnetham Players school pantomime programme cover competition",
            "https://suffolknews.co.uk/bury-st-edmunds/news/children-s-artistic-talents-on-display-in-pantomime-progra-9494010",
            1
        ),
        Candidate(
            "Bathampton举办首次灯笼游行",
            "Bathampton first lantern parade and tree switch-on",
            "https://bathdaily.co.uk/bathampton-lantern-parade-tree-switch-on",
            1
        ),
        Candidate(
            "Creswell学生为火车站创作壁画",
            "Young people transform Creswell railway station with mural",
            "https://artsderbyshire.org.uk/news/whats-on-and-events-news/local-young-people-help-transform-creswell-railway-station-with-striking-new-mural",
            1
        ),
        Candidate(
            "Kingsbridge学生完成永久性校园壁画",
            "Young artists leave their mark on Kingsbridge with school mural",
            "https://harbourhouse.org.uk/news/young-artists-leave-their-mark-on-kingsbridge-with-permanent-school-mural",
            1
        ),
        Candidate(
            "Gosport年轻人通过艺术表达社区友善主题",
            "Young people celebrate kindness in Gosport through art",
            "https://portsmouth.co.uk/news/gosport-kindness-artwork-poetry-music-9384156",
            1
        ),
        Candidate(
            "Swindon儿童艺术俱乐部达到创作时数里程碑",
            "Swindon children's art club reaches creativity milestone",
            "https://swindonnow.co.uk/swindon/community/swindon-childrens-art-club-reaches-major-creativity-milestone",
            1
        ),
        Candidate(
            "Barnesville图书馆发起手套和围巾捐赠活动",
            "Help fill the mitten tree at Barnesville library",
            "https://barnesvillenews.org/2026/12/11/help-fill-the-mitten-tree",
            1
        ),
        Candidate(
            "Hammondsport图书馆举办宠物丑毛衣比赛",
            "Ugly sweater contest for you and your pet",
            "https://hammondsportlibrary.org/event/ugly-sweater-contest-for-you-your-pet",
            1
        ),
        Candidate(
            "Stockton图书馆举办蛋糕义卖活动",
            "Library supporters hold cookie sale",
            "https://telegraphherald.com/news/tri-state/article_6b620f54-9a71-423f-93a9-be8585b0d1c8.html",
            1
        ),
        Candidate(
            "Plains艺术学生为当地商家绘制节日装饰",
            "Plains art students bring holiday cheer to local businesses",
            "https://dailyinterlake.com/news/2026/dec/11/plains-art-students-bring-holiday-cheer-to-local-b",
            1
        ),
        Candidate(
            "Mastics-Moriches-Shirley图书馆举办微型艺术活动",
            "Tiny Art, Big Creativity at community library",
            "https://southshorepress.com/local/tiny-art-big-creativity-at-mastics-moriches-shirley-community-library-98e44a96",
            1
        ),
        Candidate(
            "Waretown图书馆展示当地画家的作品",
            "Bud Sylvester exhibits paintings at Waretown Library",
            "https://njshorewave.com/news/bud-sylvester-oil-paintings-waretown-library-december-2026",
            1
        ),
        Candidate(
            "Greenwich高中学生举办图书馆艺术展",
            "Greenwich High School student art at Cos Cob Library",
            "https://fairfieldcountywave.com/news/greenwich-high-school-student-art-cos-cob-library-december-2026",
            1
        ),
        Candidate(
            "Suarez赢得当地We Love Art艺术比赛",
            "Suarez wins We Love Art competition",
            "https://greensburgdailynews.com/news/local_news/suarez-wins-we-love-art-competition/article_5eb32059-1340-4366-950e-e848b8c65640.html",
            1
        ),
        Candidate(
            "Jericho图书馆揭幕社区艺术拼贴作品",
            "Symbols of Home community art project unveiled",
            "https://longislandpress.com/2026/12/14/jericho-library-symbols-hope",
            1
        ),
        Candidate(
            "Templeton图书馆用巨型蝴蝶结感谢社区",
            "Templeton library wrapped in giant bow to thank community",
            "https://pasoroblesdailynews.com/templeton-library-wrapped-in-giant-bow-to-thank-community/228000",
            1
        ),
        Candidate(
            "Oconomowoc图书馆举办饼干义卖",
            "Friends of Oconomowoc Library cookie sale",
            "https://gmtoday.com/oconomowoc_enterprise/news/friends-of-the-oconomowoc-library-to-hold-cookie-sale-dec-12/article_fc3a173b-f135-5c72-9572-1919716f776f.html",
            1
        ),
        Candidate(
            "Rock Valley当地明星舞蹈活动为图书馆筹款",
            "Dancing with the Rock Valley Stars benefits public library",
            "https://siouxcountyradio.com/local-news/dancing-with-the-rock-valley-stars-debuts-at-holly-jolly-days-to-benefit-public-library",
            1
        ),
        Candidate(
            "帕萨迪纳小学举办社区资源联络活动",
            "Community School Gathering to Connect Families With Resources Saturday",
            "https://pasadenanow.com/main/community-school-gathering-to-connect-families-with-resources-saturday",
            1
        ),
        Candidate(
            "Summerland社区志愿者开展校园美化活动",
            "Summerland community gathers for School Beautification Day",
            "https://www.coastalview.com/news/summerland-community-gathers-for-school-beautification-day/article_162bd03b-a867-49ae-a01a-7e4824556674.html",
            1
        ),
        Candidate(
            "Gary学区举办节日家庭资源援助活动",
            "Gary Schools to Host Holiday Help Fair December 18, Bringing Resources and Holiday Cheer to Families",
            "https://chicagocrusader.com/gary-schools-to-host-holiday-help-fair-december-18-bringing-resources-and-holiday-cheer-to-families/",
            1
        ),
        Candidate(
            "Stewart图书馆举办圣诞开放日及募款活动",
            "Stewart Library Hosts Christmas Open House",
            "https://www.conroenews.org/news/stewart-library-hosts-christmas-open-house",
            1
        )
    )



    // Additional 40 user-approved level-one calibration examples.
    // These are title-level references; source metadata is not fabricated.
    internal val LEVEL_ONE_ADDITIONAL_TITLES = listOf(
        "Webb City男子庆祝100岁生日",
        "Nottingham居民Miriam Tomlinson庆祝100岁生日",
        "Cottage Grove居民Maxine Aldridge庆祝100岁生日",
        "Bedford居民Paul King庆祝90岁生日",
        "一名当地居民获得视觉艺术奖",
        "一名当地居民通过植物分享活动联系邻居",
        "Brookhaven学生年度艺术展",
        "Parsons摄影艺术比赛",
        "Monmouth公共图书馆Tiny Art Show获奖者公布",
        "弗吉尼亚地区青少年艺术展获奖者公布",
        "Lincoln Parish学校学生艺术展",
        "Bay Village学生获得PTA艺术比赛奖项",
        "Cooperstown小学创办学生报纸",
        "Peterborough儿童自然主题绘画比赛",
        "学生为当地社区创作壁画",
        "学生参加地方社区志愿美化活动",
        "Norwood举办Art in Bloom花艺展",
        "Cohasset图书馆举办Books in Bloom花艺展",
        "Needham图书馆举办Art in Bloom",
        "Wollaston图书馆举办Petals & Pages活动",
        "社区花园俱乐部举办Scarecrow Contest并捐款",
        "Ipswich居民开展植物交换活动",
        "Malden社区花园举办年度植物交换",
        "Port St. Joe花园俱乐部举办花展",
        "Westmont图书馆花园获得团队合作奖",
        "一名居民在家门外建立免费植物分享箱",
        "11岁男孩创办社区周报",
        "学生为养老社区创办双周报",
        "Tinc Road小学学生捐赠小型图书馆",
        "青少年在图书馆参加每周音乐表演活动",
        "当地居民赢得健康老龄化艺术奖",
        "学生获得地方作文比赛奖项",
        "当地学校举行年度钓鱼比赛",
        "当地社区举办写作比赛并公布获奖作品",
        "当地学校举办学生艺术展",
        "当地居民组织社区花园种植活动"
    )

    // User-approved level-two batch: 50 additional event-title references.
    // These are intentionally stored as title-level calibration examples.
    internal val LEVEL_TWO_ADDITIONAL_TITLES = listOf(
        "Baker's Cottage雪皮芋头月饼因产品安全问题召回",
        "Bestore手撕面包未标注牛奶过敏原被召回",
        "Bibik's Choice鱼块未标注鸡蛋过敏原被召回",
        "Binggrae西瓜冰棒未标注牛奶过敏原被召回",
        "Chewly腰果饼干未标注花生过敏原被召回",
        "Fish Burger Ikan Sultan未标注鸡蛋过敏原被召回",
        "Four Seasons Durian迷你榴莲月饼因细菌指标问题召回",
        "Gerber儿童磨牙棒因潜在窒息风险召回",
        "Good's花生糕未标注牛奶过敏原被召回",
        "Haichijia蛤蜊粉未标注小麦过敏原被召回",
        "HAK羽衣甘蓝产品可能含橡胶碎片被召回",
        "Happy Family燕麦饼干未标注牛奶过敏原被召回",
        "Jing Li Hwa鱼籽鱼丸未标注鸡蛋过敏原被召回",
        "Li Chuan海鲜卷未标注鸡蛋过敏原被召回",
        "Smoof巴西莓雪葩未标注牛奶过敏原被召回",
        "Supremely Gourmet黑巧克力未标注牛奶过敏原被召回",
        "Baxters切片酸黄瓜未标注芥末过敏原被召回",
        "Ottolenghi皮塔饼片未标注芹菜和芥末过敏原被召回",
        "Asda薯片因包装过敏原标注错误被召回",
        "Cheshire Farm焦糖冰淇淋未标注榛子过敏原被召回",
        "Vegan Patty Lady咖喱馅饼未标注芹菜过敏原被召回",
        "Gold Plum醋因检测结果假阳性撤销召回",
        "Ji Xiang黑瓜子因甜味剂超标被召回",
        "Select MadeGood燕麦棒可能含金属碎片被召回",
        "Cape Herb调味产品可能含塑料碎片被召回",
        "Milo零食棒可能含异物被召回",
        "Bomberry产品可能含金属碎片被召回",
        "Cocobella椰子酸奶未标注牛奶过敏原被召回",
        "Tasti产品可能含金属碎片被召回",
        "Longan果肉未标注二氧化硫被召回",
        "Ohm葡萄干未标注二氧化硫被召回",
        "腌制珍珠蒜头因二氧化硫超标被召回",
        "菠萝干未标注二氧化硫被召回",
        "Nangis松露布里奶酪因李斯特菌风险被召回",
        "Reflets de France奶酪因大肠杆菌风险被召回",
        "Vieux Porche奶酪因李斯特菌风险被召回",
        "Morbier奶酪因产志贺毒素大肠杆菌风险被召回",
        "Jing Li Hwa鱼丸未标注过敏原被召回",
        "Supremely Gourmet薄荷及橙味黑巧克力扩大召回",
        "Bukit Panjang部分居民因供水中断受影响",
        "Kim Tian Road部分住户因水管破裂停水",
        "Lavender约20户居民因地下水管破裂停水",
        "Farrer Park约100户居民因水管泄漏停水",
        "Commonwealth部分组屋因施工损坏水管供水中断",
        "Hougang部分地区发生短暂停电",
        "Clementi水管破裂造成局部供水中断",
        "Phoenix Park办公园区因水管破裂供水中断",
        "Simei社区庆祝活动舞台背景倒塌造成轻伤",
        "Tessensohn Road水管泄漏导致道路维修封闭",
        "Sengkang部分组屋及学校发生短暂停电"
    )



    // Second user-approved level-two batch: 50 additional local/company service events.
    // Stored as title-level calibration references, as requested.
    internal val LEVEL_TWO_SECOND_BATCH_TITLES = listOf(
        "Fort Wayne公共图书馆调整主馆停车管理",
        "Portsmouth讨论向非居民收取市政停车费",
        "英国小镇拟向每户收取40英镑以维持免费停车",
        "Brighton提出冻结停车费及调整图书馆预算",
        "Warrington图书馆面临关闭以节省财政开支",
        "圣迭戈市议会恢复部分娱乐中心和图书馆开放时间",
        "Baildon休闲中心关闭挽救行动失败",
        "Cefn Fforest休闲中心缩短开放时间",
        "Ennerdale休闲中心因节能改造暂时关闭",
        "Caerphilly两家休闲中心避免关闭但缩减开放时间",
        "New Tredegar休闲中心面临开放时间缩减",
        "圣迭戈决定在Balboa公园实行收费停车",
        "Strava将年度运动回顾功能放入付费订阅",
        "微软Lens应用宣布退役",
        "Pocket阅读应用宣布停止服务",
        "Dictionary.com付费应用用户保存的单词列表遭删除",
        "亚马逊宣布关闭Try Before You Buy服务",
        "Rewind Mac应用宣布停止运营",
        "Nova Launcher宣布停止运营",
        "Bumble停止Fruitz和Official两款应用",
        "Zelle关闭独立转账应用，用户仍可通过银行使用服务",
        "First Bus调整莱斯特当地公交服务",
        "肯特郡477路公交线路撤销",
        "伯明翰公交网络公布2025年11月调整",
        "Omnitrans公布2025年8月公交服务调整",
        "King County Metro调整部分公交线路",
        "AVTA公布当地公交线路时刻调整",
        "Xpress通勤公交调整部分线路班次",
        "Dumfries and Galloway撤销部分低客流公交线路",
        "波士顿MBTA公布秋季公交和轨道交通调整",
        "Go Cornwall Bus撤销Bodmin至Liskeard的11路公交",
        "剑桥郡部分公交线路因成本过高被撤销",
        "Ramsey至Peterborough的31路公交将停止运营",
        "Hampshire居民反对社区公交削减计划",
        "Avelo停止Lakeland至Charlotte航线",
        "澳大利亚Nexus暂停Broome、Kununurra和Darwin之间的区域航班",
        "Avelo停止Concord至Wilmington航线",
        "Lloyds银行网点关闭令英国诺福克一座城镇失去银行",
        "Oswestry一家Co-op商店关闭可能导致当地邮局服务消失",
        "格洛斯特Northgate Street多家商店关闭",
        "Wolverhampton市中心M&S门店关闭",
        "Dudley一家书店宣布关闭实体门店",
        "Tesco Bulwell大型超市因建筑安全问题暂时关闭",
        "罗切斯特大学调整校园餐饮运营模式",
        "Loyola Marymount大学更换校园餐饮服务商",
        "Principia学院调整校园餐饮服务及用餐计划",
        "Binghamton大学公布校园餐饮服务改进措施",
        "Winthrop大学更换校园餐饮服务供应商",
        "爱荷华大学调整校园停车收费标准",
        "北达科他大学调整校园停车区域和收费"
    )


    // Third user-approved level-three batch: 50 medium-impact event references.
    // Stored as title-level calibration references and activated in REFERENCES.
    internal val LEVEL_THREE_TITLES = listOf(
        "加拿大联邦公共服务部门罢工结束，双方达成临时协议",
        "加拿大安大略省酒类零售员工罢工后达成临时协议",
        "亚马逊关闭魁北克仓库并裁减约1800个岗位",
        "加拿大航空乘务员罢工导致全国航班运行受扰",
        "美国联邦航空局限制波音737 MAX产量扩张",
        "阿拉斯加航空客机机身面板脱落后启动机队检查",
        "美国多家航空公司因CrowdStrike软件故障暂停航班",
        "微软云服务故障导致多个国家的企业服务中断",
        "英国泰晤士水务公司因污水处理违规被处以巨额罚款",
        "欧盟正式实施《人工智能法案》首批监管要求",
        "欧盟通过新规要求大型平台加强数字市场竞争",
        "美国最高法院收紧联邦机构解释法律的权限",
        "欧洲人权法院裁定瑞士气候政策未充分保护老年女性",
        "韩国法院裁定政府气候政策需提供更充分的减排保障",
        "国际海洋法法庭认定温室气体排放属于海洋污染范畴",
        "美国多州法院受理针对大型能源企业的气候诉讼",
        "欧盟批准高海生物多样性条约并推进成员国落实",
        "美国最高法院缩小部分联邦环境评估要求的适用范围",
        "英国监管机构要求供水企业整改污水基础设施问题",
        "法国农民抗议活动迫使政府调整部分农业政策",
        "德国铁路员工罢工导致全国铁路服务大范围延误",
        "英国铁路工会与运营商达成薪资协议，结束阶段性罢工",
        "加拿大邮政劳资争议导致邮件和包裹投递延迟",
        "美国港口工人短期罢工扰乱东海岸和墨西哥湾港口作业",
        "荷兰农民抗议氮排放政策引发多地交通受阻",
        "印度部分地区高温天气导致学校调整上课安排",
        "日本能登半岛地震后当地铁路和公共设施持续修复",
        "意大利北部洪水导致多个城镇交通和公共服务中断",
        "巴西南部洪灾造成大范围居民撤离和基础设施受损",
        "加拿大西部野火迫使多个社区发布疏散令",
        "美国夏威夷毛伊岛野火后当地重建与土地安置争议持续",
        "西班牙暴雨洪灾导致瓦伦西亚地区公共交通和学校停摆",
        "肯尼亚洪灾冲毁道路并影响多个县的公共服务",
        "菲律宾火山活动导致周边社区疏散和航班调整",
        "台湾地震导致花莲地区道路、铁路和旅游服务受影响",
        "巴尔的摩桥梁坍塌后美国东海岸港口航运受到影响",
        "苏伊士运河航运受阻促使多家航运公司改道非洲",
        "红海安全风险导致亚洲至欧洲航线运输时间延长",
        "欧洲多国机场系统故障造成旅客滞留和航班延误",
        "日本新干线因设备故障暂停部分线路运营",
        "澳大利亚主要电信运营商故障导致全国用户通信中断",
        "加拿大部分省份因网络攻击暂停政府在线服务",
        "英国地方议会遭网络攻击导致公共服务和预约系统中断",
        "美国大型零售商数据泄露影响数百万客户信息",
        "欧洲汽车制造商因供应链短缺暂停部分工厂生产",
        "日本汽车制造商因质量认证问题暂停部分车型出货",
        "美国大型银行系统故障导致客户短时间无法使用转账服务",
        "英国大型零售连锁店因经营压力宣布关闭部分门店",
        "欧盟对大型科技平台启动数字市场规则合规调查",
        "美国对主要进口商品加征关税引发贸易伙伴反制措施"
    )


    // Fourth user-approved level-three batch: 50 additional title-level calibration examples.
    // These are stored separately so the two 50-item batches can be counted and audited.
    internal val LEVEL_THREE_SECOND_BATCH_TITLES = listOf(
        "美国加州 Providence Santa Rosa 医院护士举行罢工",
        "美国 Henry Ford Genesys 医院护士结束长期罢工",
        "美国 Allina Health 医生举行罢工争取首份集体合同",
        "美国 Cleveland Clinic Lutheran 医院员工结束罢工",
        "美国 Allina Health 临终关怀护士举行罢工",
        "美国 Prime Healthcare 四家医院员工举行联合罢工",
        "美国 Mount Nittany 医疗中心护士举行罢工",
        "美国 Brigham and Women's 医院护士举行罢工",
        "美国 Ascension 医院护士举行短期罢工",
        "美国 MyMichigan 医疗中心护士举行罢工",
        "美国芝加哥 St. Mary of Nazareth 医院护士举行罢工",
        "美国缅因州 Houlton 地区医院护士举行罢工",
        "美国新奥尔良大学医学中心护士举行罢工",
        "美国 MultiCare Yakima 医院技术人员结束罢工",
        "美国 Kaiser Permanente 医疗人员举行声援罢工",
        "西班牙 Acosol 水务公司遭遇网络攻击",
        "美国 fairlife 乳制品生产业务因勒索软件暂停",
        "美国 Boston Scientific 医疗设备企业发生网络安全事件",
        "日本 T&K TOKA 涂料企业遭勒索软件攻击",
        "马来西亚丹戎帕拉帕斯港遭网络攻击",
        "俄罗斯 Piskarevsky 乳品厂遭遇网络攻击",
        "德国 LABERTALER 饮料企业遭勒索软件攻击",
        "瑞士 Stadler Rail 供应商数据交换平台遭入侵",
        "美国 Abbott 癌症诊断业务发生数据泄露事件",
        "美国北卡罗来纳州港口遭网络攻击",
        "法国 CEVA Logistics 欧洲仓库遭网络攻击",
        "美国科罗拉多州两家小型水务机构遭网络入侵",
        "美国南达科他州 Rapid City 污水处理设施遭网络攻击",
        "美国密歇根州部分供水系统遭网络攻击",
        "美国新泽西州供水系统自动化控制遭网络攻击",
        "美国环保署调整区域雾霾治理规则",
        "美国环保署推迟部分饮用水 PFAS 标准合规期限",
        "美国煤灰处置规则拟给予部分燃煤电厂延期",
        "美国天然气设施甲烷排放监管规则发生调整",
        "美国新污染源审查许可规则发生变化",
        "美国联邦能源监管委员会推进区域输电规划",
        "美国阿拉斯加国家石油储备区油气租赁政策调整",
        "美国清洁汽车排放监管规则面临重新调整",
        "美国部分州空气污染治理计划遭到环保组织挑战",
        "美国联邦海上风电项目审批政策发生变化",
        "美国特拉华州 E-ZPass 客户网站因安全事件暂停服务",
        "美国 Cook County 法院系统遭网络攻击，电子立案服务受影响",
        "美国阿拉巴马州退休系统因网络攻击暂时关闭线上服务",
        "美国德克萨斯州环保委员会网络事件导致多个IT系统停运",
        "美国西北佛罗里达州飓风后邮政投递暂停",
        "美国纽约州医院员工集体谈判影响原定罢工安排",
        "美国纽约州法院就酒店员工最低工资案件作出赔偿裁决",
        "美国特拉华州竞选财务披露法律诉讼获得上诉法院裁决",
        "美国联邦法院审理州级医疗执照对跨州远程医疗的影响",
        "美国联邦法院审理铁路公司与芝加哥通勤铁路运营权纠纷"
    )



    // Fourth user-approved level-four batch: 100 title-level calibration examples.
    // These are title-only candidates from the conversation, not independently source-verified records.
    internal val LEVEL_FOUR_TITLES = listOf(
        "叙利亚阿萨德政权垮台，结束长期执政",
        "韩国宣布紧急戒严引发宪政危机",
        "德国执政联盟解体，提前举行联邦选举",
        "法国国民议会选举导致政治格局剧烈变化",
        "罗马尼亚总统选举因外国干预疑虑被取消",
        "孟加拉国政府更迭，前总理离境",
        "美国总统大选导致外交政策方向重大转变",
        "英国工党赢得大选，结束保守党长期执政",
        "日本执政联盟失去国会多数席位",
        "南非非国大失去国会多数地位",
        "印度大选后执政党失去单独多数",
        "格鲁吉亚加入欧盟进程引发国内政治危机",
        "委内瑞拉总统选举结果引发国际争议",
        "海地过渡政府面临严重治理危机",
        "巴基斯坦大选后政治对立持续升级",
        "伊朗总统莱希意外去世引发最高层权力交接",
        "美国政府对联邦机构实施大规模行政改革",
        "欧盟推动重大移民与庇护制度改革",
        "欧洲议会选举改变多个国家的政治力量格局",
        "格鲁吉亚政府暂停推进欧盟入盟谈判引发政治动荡",
        "以色列与伊朗直接军事冲突升级",
        "美国直接参与打击伊朗核设施",
        "以色列与黎巴嫩达成停火安排",
        "俄罗斯与朝鲜签署全面战略伙伴关系条约",
        "朝鲜向俄罗斯提供军事支持引发欧洲安全担忧",
        "北约扩大成员国范围，瑞典正式加入",
        "红海航运危机持续冲击国际贸易",
        "乌克兰战事扩展至俄罗斯境内",
        "俄罗斯与乌克兰能源基础设施遭持续破坏",
        "叙利亚政权更迭改变中东地缘政治格局",
        "伊朗与以色列之间的对抗从代理冲突转向直接交锋",
        "北约调整欧洲东翼防务部署",
        "美国与菲律宾扩大军事合作",
        "日本、美国、韩国强化三边安全合作",
        "中国与菲律宾南海争端持续升级",
        "苏丹内战造成大规模人道主义危机",
        "红海危机迫使国际航运企业调整主要航线",
        "欧洲国家重新讨论国防开支和军事动员政策",
        "美国扩大对乌克兰军事援助政策调整",
        "中东冲突引发地区国家外交与安全政策重新调整",
        "美国宣布大规模对外关税政策，引发全球贸易摩擦",
        "中国对稀土出口实施管制，影响国际关键矿产供应链",
        "日本央行结束长期负利率政策",
        "美国联邦储备系统启动降息周期",
        "欧洲央行启动降息周期",
        "中国房地产行业风险持续影响金融与地方财政",
        "美国对先进半导体出口实施进一步限制",
        "美国对中国电动汽车及关键产品提高关税",
        "欧盟对中国电动汽车实施反补贴关税",
        "红海航运危机推高国际运输成本",
        "全球主要航运企业大规模调整运输路线",
        "俄罗斯被冻结海外资产问题成为国际金融争议",
        "多国主权债务重组引发国际债务风险关注",
        "阿根廷实施激进经济改革",
        "埃塞俄比亚发生主权债务违约",
        "美国银行监管机构披露重大网络安全事件",
        "中国与美国围绕半导体和人工智能技术展开新一轮限制措施",
        "欧盟推动关键原材料供应链自主化",
        "国际能源市场受到中东局势持续影响",
        "全球主要经济体围绕产业补贴和贸易保护展开竞争",
        "Salt Typhoon事件暴露美国电信系统安全风险",
        "美国财政部披露重大网络入侵事件",
        "美国银行监管机构确认重大邮件系统安全事件",
        "印度尼西亚国家数据中心遭网络攻击",
        "韩国SK Telecom披露重大用户数据安全事件",
        "美国政府机构遭遇持续性网络间谍活动",
        "法国政府部门披露重大网络安全事件",
        "非洲联盟机构遭遇大规模网络攻击",
        "日本宇宙航空研究开发机构遭受网络攻击",
        "加拿大皇家骑警调查网络安全事件",
        "英国国防部相关承包商发生数据泄露事件",
        "欧洲多个国家政府机构遭遇网络间谍活动",
        "美国政府发现关键基础设施网络遭长期渗透",
        "罗马尼亚选举系统遭网络攻击及信息操纵疑虑",
        "美国网络安全部门发现针对关键基础设施的恶意软件活动",
        "法国医疗保险机构发生大规模个人数据泄露",
        "萨尔瓦多国家数字钱包发生重大数据泄露",
        "韩国电商平台发生大规模用户信息泄露",
        "全球企业使用的云服务及第三方系统遭连锁攻击",
        "国际防务供应链成为国家级网络间谍活动目标",
        "全球霍乱疫情持续扩大，多个国家公共卫生系统承压",
        "WHO宣布猴痘疫情构成国际关注的突发公共卫生事件",
        "卢旺达暴发马尔堡病毒病疫情",
        "登革热疫情在多个地区持续扩散",
        "苏丹多地发生复合型传染病与粮食安全危机",
        "2024年全球气温首次全年超过工业化前水平1.5℃左右",
        "美国洛杉矶地区发生大规模山火灾害",
        "东南亚遭遇台风摩羯引发的严重灾害",
        "日本能登半岛发生强震，基础设施受到严重影响",
        "台湾花莲发生强震，交通与基础设施受损",
        "巴西南部发生严重洪灾，城市基础设施和经济活动受到冲击",
        "美国多州遭遇重大飓风灾害",
        "韩国发生大规模山火，多个地区启动紧急应对",
        "加拿大野火季节扩大，影响多个地区",
        "亚马孙流域严重干旱影响水运与生态系统",
        "全球粮食安全危机持续恶化",
        "多国遭遇严重干旱，影响农业生产与水资源供应",
        "美国发生重大化工设施事故，引发环境与公共安全问题",
        "欧洲遭遇极端高温，公共基础设施和能源系统承压",
        "全球极端天气灾害造成重大经济损失与基础设施破坏"
    )

    // Fifth-level calibration candidates: 100 extreme-impact event/scenario archetypes.
    // These are scenario/title patterns, not claims that each event has occurred or verified news records.
    internal val LEVEL_FIVE_TITLES = listOf(
        "多国爆发全面战争并导致多个核国家直接交战",
        "核武器在国家间冲突中被实际使用",
        "核国家之间发生大规模战略核交换",
        "核武器意外发射并引发跨国核危机",
        "主要核国家进入持续性全面战争状态",
        "大国军事冲突扩展为多个战区的全球性战争",
        "联合国确认发生大规模跨境侵略并启动全球紧急机制",
        "重要核国家政权失控并引发核武器安全危机",
        "核武器材料或设施失控造成跨国核安全紧急事件",
        "多个国家同时进入战争动员并导致全球安全秩序崩溃",
        "全球主要海上通道因大国战争长期中断",
        "大国冲突导致国际军控体系全面失效",
        "核国家之间发生直接军事交火并进入最高级别戒备",
        "全球性战争导致多个大洲的国家卷入军事冲突",
        "主要军事联盟集体参战并引发世界范围战争",
        "大规模核事故造成跨国长期污染与撤离",
        "核威胁升级导致多个国家启动国家级紧急状态",
        "全球主要军控条约体系崩溃并引发军备竞赛失控",
        "大国战争导致国际航运、能源和粮食供应同时中断",
        "联合国确认全球安全局势进入全面战争紧急状态",
        "一个拥有核武器的大国发生国家政权崩溃并出现领土分裂",
        "多个主要国家同时发生政权崩溃并引发全球秩序危机",
        "世界主要大国之间断绝外交关系并进入全面对抗",
        "联合国安理会常任理事国之间爆发直接军事冲突",
        "主要国家联盟体系瓦解并导致全球安全架构重组",
        "重要国家发生宪政崩溃并导致中央政府失去全国控制",
        "核国家发生内战并引发核武器指挥控制体系失灵",
        "全球多个关键地区同时爆发政权更迭与跨境冲突",
        "主要国际组织集体失去协调能力并出现全球治理真空",
        "重要国家解体引发多个地区跨境战争和难民危机",
        "大国宣布退出核心国际安全机制并建立对立阵营",
        "全球主要国家同时实施长期边境封锁和人员流动限制",
        "重要海峡与国际战略通道在多国冲突中长期关闭",
        "多个国家同时发生军事政变并改变国际力量格局",
        "世界主要大国之间形成长期军事对峙并切断战略沟通",
        "全球范围内出现多个国家无法维持基本国家治理的连锁危机",
        "国际法与战后主权秩序遭到系统性破坏并引发多国战争",
        "主要国际安全保障体系失效并导致多个盟国安全承诺崩溃",
        "全球范围内出现大规模国家解体及跨境权力真空",
        "主要大国之间的战略危机导致全球外交与安全体系重构",
        "全球主要金融中心同时发生系统性银行挤兑与支付体系停摆",
        "全球金融市场发生跨区域连锁崩盘并导致国际信贷冻结",
        "全球主要储备货币信用体系发生系统性崩溃",
        "国际支付清算网络长期中断并导致跨境贸易结算停摆",
        "多家全球系统重要性银行同时倒闭并引发国际金融危机",
        "全球主权债券市场发生连锁违约并导致多个国家财政失灵",
        "全球能源供应突然长期中断并引发世界性经济停摆",
        "全球粮食贸易体系崩溃并导致多个国家出现严重饥荒",
        "全球关键矿产供应链全面中断并造成主要工业体系停产",
        "全球航运保险和海上贸易融资体系失效并导致贸易大规模停摆",
        "全球主要经济体同时陷入严重金融危机和长期经济萧条",
        "国际货币体系发生重大断裂并导致主要货币无法自由兑换",
        "全球金融衍生品市场出现系统性违约并引发跨国金融机构危机",
        "全球互联网商业基础设施和跨境支付同时长期瘫痪",
        "多个主要经济体同时实施资本管制并冻结大规模跨境资产",
        "全球石油与天然气供应中断引发持续性世界经济危机",
        "全球关键粮食出口国同时停止出口并引发国际粮食危机",
        "国际贸易体系因主要经济体全面贸易禁运而陷入长期停顿",
        "全球债务危机导致多个系统重要经济体同时失去融资能力",
        "全球经济出现跨区域供应链断裂并造成长期工业生产崩溃",
        "全球互联网核心路由基础设施发生大范围长期瘫痪",
        "全球主要卫星导航系统同时失效并影响跨国交通与基础设施",
        "多国电网遭到协调性攻击并导致跨洲大规模停电",
        "全球主要海底通信电缆遭系统性破坏并造成国际通信中断",
        "全球云计算核心平台同时发生长期故障并导致关键服务停摆",
        "多个国家的核电站控制系统遭协同攻击并引发重大安全危机",
        "全球金融交易和支付核心网络遭攻击并长期无法恢复",
        "全球航空交通管理系统遭大规模攻击并导致国际航空运输停摆",
        "多个国家的供水与污水处理核心系统同时失效",
        "全球主要港口自动化与物流系统遭攻击并导致海运供应链中断",
        "全球卫星通信网络遭破坏并影响国家级应急通信",
        "跨国恶意软件攻击导致多个国家关键基础设施同时失控",
        "全球主要数据中心发生连锁故障并造成关键数据大规模不可恢复丢失",
        "国家级网络攻击导致多个政府核心系统长期无法运行",
        "全球定位、授时和导航基础设施同时发生系统性故障",
        "国际电信骨干网络遭到破坏并导致多国通信孤岛化",
        "全球主要半导体制造与设计基础设施遭系统性破坏并长期停产",
        "跨国网络攻击同时瘫痪医院、能源和金融等关键公共服务",
        "全球海底能源管线与通信设施遭多点破坏并导致跨国供应中断",
        "大规模网络攻击破坏多个国家的战略预警与应急指挥系统",
        "新型高致死性传染病在全球多洲持续传播并造成国际公共卫生紧急状态",
        "高传播性新发病原体引发全球范围持续性大流行",
        "多国同时发生严重公共卫生崩溃并导致医疗系统失去救治能力",
        "全球抗生素耐药性危机导致常见感染出现大范围不可治疗情况",
        "跨国粮食生产体系遭遇连续性灾害并引发全球性饥荒",
        "全球淡水供应系统出现大范围长期失效并引发跨国生存危机",
        "全球性极端气候灾害导致多个粮食主产区连续歉收",
        "大规模火山喷发造成全球气候异常并严重破坏粮食生产",
        "全球主要生态系统发生连锁崩溃并威胁人类基本生存条件",
        "全球海洋生态系统急剧恶化并导致重要渔业资源大规模崩溃",
        "全球范围内发生严重核污染并造成长期跨境环境与健康危机",
        "全球性太阳风暴摧毁大范围电网、卫星和通信基础设施",
        "多个大洲同时发生极端高温并导致大规模人口无法安全居住",
        "全球主要河流流域同时发生长期干旱并引发跨国水资源危机",
        "全球主要粮仓遭遇复合型气候灾害并造成国际粮食供应崩溃",
        "新型病原体同时感染人类和关键农业物种并引发复合型生存危机",
        "全球性海平面快速上升导致多个沿海人口中心长期撤离",
        "大规模生物安全事故造成跨境传播并引发全球公共卫生危机",
        "全球生态与气候临界系统出现不可逆转变化并威胁长期人类生存",
        "全球多区域复合灾害同时冲击能源、粮食、水资源和公共卫生系统"
    )

    // The active reference set contains 100 samples for each of levels one through five.
    // Each incoming article is still scored independently.
    // calibration reference set. Each incoming article is still scored independently.
    internal val REFERENCES = LEVEL_ONE_CANDIDATES.map { candidate ->
        Reference(title = candidate.title, level = candidate.level)
    } + LEVEL_ONE_ADDITIONAL_TITLES.map { title ->
        Reference(title = title, level = 1)
    } + (LEVEL_TWO_ADDITIONAL_TITLES + LEVEL_TWO_SECOND_BATCH_TITLES).map { title ->
        Reference(title = title, level = 2)
    } + (LEVEL_THREE_TITLES + LEVEL_THREE_SECOND_BATCH_TITLES).map { title ->
        Reference(title = title, level = 3)
    } + LEVEL_FOUR_TITLES.map { title ->
        Reference(title = title, level = 4)
    } + LEVEL_FIVE_TITLES.map { title ->
        Reference(title = title, level = 5)
    }

    private val activeReferences = REFERENCES

    private val referenceFeatureSets: List<Set<String>> by lazy {
        REFERENCES.map { extractFeatures(it.title).keys }
    }
    private val inverseDocumentFrequency: Map<String, Double> by lazy {
        val documentFrequency = mutableMapOf<String, Int>()
        referenceFeatureSets.forEach { features ->
            features.forEach { feature ->
                documentFrequency[feature] = (documentFrequency[feature] ?: 0) + 1
            }
        }
        documentFrequency.mapValues { (_, count) ->
            ln((activeReferences.size + 1.0) / (count + 1.0)) + 1.0
        }
    }
    private val referenceVectors: List<Map<String, Double>> by lazy {
        activeReferences.map { vectorize(it.title, 1.0) }
    }

    fun rate(title: String, summary: String = "", body: String = ""): Int {
        if (activeReferences.isEmpty()) return 4
        val normalizedTitle = normalize(title)
        activeReferences.firstOrNull { normalize(it.title) == normalizedTitle }?.let { return it.level }
        val titleVector = vectorize(title, 1.0)
        val summaryVector = vectorize(summary, 1.0)
        val bodyVector = vectorize(body.take(MAX_BODY_CHARS), 1.0)

        val ranked = activeReferences.indices.map { index ->
            val similarity =
                cosine(titleVector, referenceVectors[index]) * TITLE_WEIGHT +
                cosine(summaryVector, referenceVectors[index]) * SUMMARY_WEIGHT +
                cosine(bodyVector, referenceVectors[index]) * BODY_WEIGHT
            index to similarity
        }.sortedByDescending { it.second }

        val nearest = ranked.take(NEIGHBOR_COUNT)
        val totalWeight = nearest.sumOf { (_, similarity) -> similarity * similarity }
        if (totalWeight <= MIN_SIMILARITY_WEIGHT) return medianReferenceLevel()

        val weightedLevel = nearest.sumOf { (index, similarity) ->
            activeReferences[index].level * similarity * similarity
        } / totalWeight

        return weightedLevel.roundToInt().coerceIn(MIN_LEVEL, MAX_LEVEL)
    }

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(Regex("""[\t\r\n]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun vectorize(text: String, fieldWeight: Double): Map<String, Double> {
        val normalized = normalize(text)
        if (normalized.isBlank()) return emptyMap()

        val counts = extractFeatures(normalized)
        if (counts.isEmpty()) return emptyMap()

        // Sublinear term frequency keeps repeated body wording from dominating.
        return counts.mapValues { (feature, count) ->
            (1.0 + ln(count)) * (inverseDocumentFrequency[feature] ?: 1.0) * fieldWeight
        }
    }

    private fun extractFeatures(normalized: String): Map<String, Double> {
        val counts = mutableMapOf<String, Double>()
        val cjkRuns = Regex("[\\u4E00-\\u9FFF]+")
        cjkRuns.findAll(normalized).forEach { match ->
            val chars = match.value
            for (size in 2..3) {
                if (chars.length < size) continue
                for (start in 0..chars.length - size) {
                    val feature = "c$size:" + chars.substring(start, start + size)
                    counts[feature] = (counts[feature] ?: 0.0) + 1.0
                }
            }
        }
        Regex("[a-z0-9]+").findAll(normalized).forEach { match ->
            val feature = "w:" + match.value
            counts[feature] = (counts[feature] ?: 0.0) + 1.0
        }
        return counts
    }

    private fun cosine(left: Map<String, Double>, right: Map<String, Double>): Double {
        if (left.isEmpty() || right.isEmpty()) return 0.0
        var dot = 0.0
        var leftNorm = 0.0
        var rightNorm = 0.0
        left.forEach { (feature, value) ->
            leftNorm += value * value
            val other = right[feature]
            if (other != null) dot += value * other
        }
        right.values.forEach { value -> rightNorm += value * value }
        if (dot <= 0.0 || leftNorm <= 0.0 || rightNorm <= 0.0) return 0.0
        return dot / (sqrt(leftNorm) * sqrt(rightNorm))
    }

    private fun medianReferenceLevel(): Int {
        val sorted = activeReferences.map { it.level }.sorted()
        return sorted[sorted.size / 2]
    }

    private const val TITLE_WEIGHT = 0.65
    private const val SUMMARY_WEIGHT = 0.25
    private const val BODY_WEIGHT = 0.10
    private const val NEIGHBOR_COUNT = 5
    private const val MAX_BODY_CHARS = 8_000
    private const val MIN_SIMILARITY_WEIGHT = 1e-12
    private const val MIN_LEVEL = 1
    private const val MAX_LEVEL = 5
}
