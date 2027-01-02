package com.atlasosint.app

data class TaiwanDomain(val name: String, val indicators: List<String>, val boundary: String)

data class TaiwanSource(
    val name: String,
    val domain: String,
    val url: String,
    val access: String,
    val method: String,
    val note: String
)

object TaiwanStraitCatalog {
    val domains = listOf(
        TaiwanDomain("一、军事与安全", listOf("两岸军事力量与部署","军机活动与空中巡逻","军舰活动与海上巡逻","军事演习与实弹训练","联合战备警巡","军事基地与设施变化","导弹活动与相关公告","防空识别区与空域活动","海上军事活动","两栖作战相关动态","军事动员与后备力量","国防预算与军购","武器装备发展与部署","军事后勤与补给","军事指挥体系与组织调整","军事事故与意外接触","海空对峙与摩擦","军事危机与冲突风险","网络战与电子战","太空与卫星军事支援"), "只收录可追溯的官方活动通报、公开统计和经核验事件；ADS-B不等于军机完整图景。"),
        TaiwanDomain("二、政治与两岸关系", listOf("两岸官方关系","两岸政府政策变化","两岸政治谈判","两岸官方沟通渠道","两岸领导人及官员表态","台湾内部政治与两岸政策","中国大陆对台政策","两岸法律与制度变化","两岸政治争议与事件","两岸交流与合作","两岸关系恶化或缓和的具体迹象","两岸重大政治活动"), "以两岸政府正式文件、法律和公开记录为主。"),
        TaiwanDomain("三、外交与国际关系", listOf("美国对台政策","美国对台军事支持","美中关系中的台湾议题","日本对台海政策","日本西南诸岛相关部署","菲律宾对台海政策","澳大利亚对台海政策","欧洲国家对台海政策","东盟国家相关立场","联合国及国际组织相关行动","外国政府外交声明","外国官员访台及相关反应","国际军事合作与联合演训","对台军售及相关制裁","国际社会危机应对","各国撤侨与旅行警告"), "区分正式政策、政府表态、媒体报道和研究机构判断。"),
        TaiwanDomain("四、海上交通与航运", listOf("台海商船通行","船舶航线变化","船舶绕行与改道","商船异常聚集或减少","港口进出量变化","港口停运或限制","海上交通管制","航行警告与禁航区","海上演习对航运的影响","渔船活动变化","海警与海上执法活动","海上搜救与事故","海上保险与战争险","国际航运公司应对措施","海上货运价格与运力变化","关键航道通行风险"), "AIS有覆盖缺口；港口月度统计不能冒充实时船舶轨迹。"),
        TaiwanDomain("五、航空与空中交通", listOf("台海民航航线","航班取消与延误","航班绕行","飞行限制与临时空域管制","航空通告（NOTAM）","机场运行变化","军民航活动相互影响","国际航空公司应对措施","空运货物变化","空中交通流量变化","空域安全事件","机场应急措施"), "民航监视数据不能用于推断未公开军机活动。"),
        TaiwanDomain("六、经济、贸易与金融", listOf("两岸贸易变化","两岸投资变化","对台经济限制与措施","经济制裁与反制裁","企业停产、迁移与撤资","台海风险相关市场波动","股票市场反应","汇率变化","债券与金融市场变化","资本流动与资金避险","企业风险评估与应对","国际贸易订单变化","贸易路线与成本变化","关税与贸易限制","供应链中断","商业信心与投资预期"), "必须有事件或政策关联证据；普通宏观经济数据只作基线。"),
        TaiwanDomain("七、半导体与关键产业", listOf("台湾半导体生产","芯片制造与产能变化","半导体设备与材料供应","芯片出口与运输","半导体企业生产调整","全球芯片供应链影响","电子制造业生产变化","关键零部件供应","企业库存与交付周期","半导体产业风险应急","产业迁移与替代产能"), "优先企业公告、海关统计、产业协会数据；产能推测单独标记。"),
        TaiwanDomain("八、能源与关键资源", listOf("石油与天然气运输","液化天然气进口与供应","能源运输路线变化","电力供应与稳定性","燃料库存与储备","能源价格变化","能源供应中断风险","电网与能源基础设施","战略物资储备","关键原材料供应","粮食与农产品供应"), "区分实际供应中断、库存统计和风险情景。"),
        TaiwanDomain("九、通信与网络基础设施", listOf("海底通信电缆","海底电缆故障与中断","国际通信链路变化","网络连接质量变化","卫星通信保障","通信基础设施安全","网络攻击事件","网络封锁与干扰","GPS与卫星导航干扰","无线电频谱异常","数据中心与云服务运行","通信应急与备份措施"), "网络异常不自动归因于台海冲突；归因必须有证据。"),
        TaiwanDomain("十、地理空间与卫星遥感", listOf("台海周边卫星影像","港口与机场活动变化","军事设施周边变化","船舶活动空间分布","航空活动空间分布","海上设施与工程变化","基础设施损毁或建设","夜间灯光变化","卫星遥感异常目标","地理信息与海岸线变化","关键区域空间变化"), "保留影像拍摄时间、空间分辨率、处理方式和授权条件。"),
        TaiwanDomain("十一、民众生活与社会影响", listOf("两岸人员往来","赴台与赴大陆旅行变化","旅游业与客流变化","人员滞留与撤离","居民生活物资供应","物价与生活成本变化","停课与学校应急措施","医疗资源与应急保障","居民避难准备","民众风险感知","社会恐慌与谣言传播","社会秩序与公共安全","两岸家庭与人员联系受影响情况"), "只有能与具体台海事件建立关系的社会数据才进入专题。"),
        TaiwanDomain("十二、民防与应急管理", listOf("民防政策与演练","防空警报与避难设施","应急指挥体系","灾害与危机响应","医疗应急体系","物资储备与分发","交通疏散安排","撤侨与人员转移预案","关键基础设施应急预案","政府危机通报","应急通信系统","战时与危机社会保障"), "区分常态应急建设与因台海局势触发的措施。"),
        TaiwanDomain("十三、法律、执法与海峡管辖", listOf("海峡相关法律政策","海域管辖主张","海警执法行动","海上拦截与检查","海上争端与执法冲突","渔业争议","海上事故调查","国际海洋法相关争议","制裁与出口管制法律","两岸司法协助与执法合作变化"), "保留法条原文、公布机关、生效日期和适用范围。"),
        TaiwanDomain("十四、情报、信息与舆论", listOf("官方信息发布","军事与安全信息披露","公开情报与OSINT调查","虚假信息与信息操纵","网络舆论变化","官方宣传与政策传播","社交媒体重大事件","信息封锁与审查","媒体报道与信息差异","重大事件的多来源核验"), "新闻和社交内容仅作为线索，需核验原始来源。"),
        TaiwanDomain("十五、科技与网络安全", listOf("网络安全事件","关键基础设施网络风险","卫星导航与定位安全","无人系统相关发展","电子侦察与电子干扰","人工智能与军事技术应用","通信技术与抗干扰能力","关键技术出口限制","科技合作与技术脱钩"), "只记录公开、可核验的事件与政策，不推断未公开能力。"),
        TaiwanDomain("十六、海洋、气象与自然环境", listOf("台海海况","海浪与海流","台风及其路径","强风与恶劣天气","海雾与能见度","海上灾害","地震与海啸风险","天气对航运的影响","天气对航空的影响","天气对军事活动的影响","自然灾害导致的基础设施中断"), "气象和海洋观测是环境背景，只有实际影响关系成立时才算局势影响。"),
        TaiwanDomain("十七、国际社会与区域安全", listOf("台海周边国家安全政策","区域军事部署变化","周边国家联合军演","区域安全合作","印太战略相关行动","周边国家边境与基地应对","区域危机沟通机制","国际安全会议与政策文件","区域国家应急准备"), "仅纳入明确涉及台海或对台海风险产生可说明影响的行动。"),
        TaiwanDomain("十八、历史、趋势与风险评估", listOf("历史台海危机","历史军事演习与部署基线","两岸关系长期趋势","军事活动频率变化","航运与航空历史基线","经济与贸易历史基线","关键事件因果链","风险指标变化","重大事件情景分析","预警信号与异常变化","既有判断的复核与修正"), "历史基线、观测事实、分析判断和预测必须分层保存。")
    )

    val sources = listOf(
        TaiwanSource("Taiwan Strait Watch：台海军事活动每日 CSV","一、军事与安全","https://taiwanstraitwatch.org/data/daily.csv","公开下载 / CC BY 4.0","CSV","依据台湾防务部门每日通报整理；每条记录保留原始通报链接，属于二次结构化数据，不替代官方原文。"),
        TaiwanSource("台湾防务部门：西南空域动态 CSV","一、军事与安全","https://www.mnd.gov.tw/API/swagger/ui/index","官方开放数据 / 免费","CSV / API目录","官方数据集页面标示不定期更新；具体资源链接可能变化。"),
        TaiwanSource("NODASS：中央气象署海洋观测站目录","四、海上交通与航运","https://nodass.namr.gov.tw/noapi/namr/v1/obs/stations/CWA","公开 API","JSON","可查询站点元数据；不同站点时间覆盖不同。"),
        TaiwanSource("NODASS：台海范围海洋观测数据","十六、海洋、气象与自然环境","https://nodass.namr.gov.tw/noapi/namr/v1/obs/Vector_CWB_FB_46757B/data/","公开 API","JSON","应用先查询站点目录，再按台海范围和站点最新可用日期抓取；部分站点可能只提供历史基线。"),
        TaiwanSource("台湾海巡署：海巡新闻 RSS", "四、海上交通与航运", "https://www.cga.gov.tw/GipOpen/wSite/rss?ctNode=650&mp=999", "官方公开 RSS / 免费", "RSS 2.0", "海巡署新闻与海上执法、救援等事件线索；新闻线索不等于完整执法事件数据库。"),
        TaiwanSource("台湾港务公司：国际商港进出船舶与吨位","四、海上交通与航运","https://www.twport.com.tw/fapi/opendata?id=13869","政府开放数据 / 免费","CSV","按月统计港口船舶艘次和吨位，不是实时 AIS。"),
        TaiwanSource("台湾交通部门航港局 iMarine：商港船舶进出月度数据","四、海上交通与航运","https://imarine.motcmpb.gov.tw/api/opendata/ship/m","政府开放数据 / 免费","JSON","直接JSON数据接口，含年月、船型、来源港、台湾港口、航线及艘次；更新频率不定。"),
        TaiwanSource("台湾民航部门","五、航空与空中交通","https://www.caa.gov.tw/","官方公开资料","网页 / 下载","需逐项确认航班、机场和 NOTAM 数据的公开范围。"),
        TaiwanSource("台湾海关贸易统计","六、经济、贸易与金融","https://portal.sw.nat.gov.tw/","官方统计平台","网页 / 下载","按月统计；保留商品编码、币值、数量、贸易伙伴和统计口径。"),
        TaiwanSource("UN Comtrade","六、经济、贸易与金融","https://comtradeapi.un.org/","国际组织 API","JSON / API","贸易统计有报告国、伙伴国、商品编码和报告延迟；不等于实时供应链状态。"),
        TaiwanSource("SIPRI Military Expenditure Database","一、军事与安全","https://www.sipri.org/databases/milex","公开历史数据库","下载数据","国防支出年度数据，不是即时军事部署数据。"),
        TaiwanSource("OpenSky Network","五、航空与空中交通","https://opensky-network.org/","公开航空数据 / 有使用限制","API","接收覆盖不完整，且不能可靠区分军民机。"),
        TaiwanSource("USGS Earthquake API","十六、海洋、气象与自然环境","https://earthquake.usgs.gov/fdsnws/event/1/query?format=geojson&minlatitude=20&maxlatitude=28&minlongitude=115&maxlongitude=130&orderby=time","公开 API","GeoJSON","仅表示指定范围地震事件，不自动构成台海局势事件。"),
        TaiwanSource("Open-Meteo Marine API","十六、海洋、气象与自然环境","https://marine-api.open-meteo.com/v1/marine?latitude=24&longitude=121&hourly=wave_height,wave_direction,wave_period&forecast_days=1","公开 API","JSON","模型预报数据，不等同于实测浮标观测。"),
        TaiwanSource("NODASS 数据目录（含 AIS 等海洋资料）","四、海上交通与航运","https://nodass.namr.gov.tw/data","开放与管制数据混合","目录 / 下载 / 申请","目录标明部分 AIS 数据为管制数据；不得将受控数据标记为可直接获取。"),
        TaiwanSource("IODA 网络中断观测","九、通信与网络基础设施","https://ioda.inetintel.cc.gatech.edu/","公开观测平台","网页 / API","网络可达性观测；异常不能单独证明攻击来源或动机。"),
        TaiwanSource("RIPE Atlas","九、通信与网络基础设施","https://atlas.ripe.net/","公开测量平台","API","探针分布和测量任务决定覆盖，不代表全网。"),
        TaiwanSource("OONI Explorer","九、通信与网络基础设施","https://explorer.ooni.org/","公开测量数据","API / 下载","网络干预测量结果须结合测试覆盖、时间和方法解释。"),
        TaiwanSource("Copernicus Data Space","十、地理空间与卫星遥感","https://dataspace.copernicus.eu/","公开数据 / 注册及配额","影像检索与下载","需记录卫星、传感器、拍摄时间、分辨率和云量。"),
        TaiwanSource("NASA FIRMS","十、地理空间与卫星遥感","https://firms.modaps.eosdis.nasa.gov/","免费注册密钥","API","热点产品不是军事目标识别结果。"),
        TaiwanSource("GEBCO 海底地形","十、地理空间与卫星遥感","https://www.gebco.net/data_and_products/gridded_bathymetry_data/","公开下载","栅格数据","静态地形背景，不是实时事件。"),
        TaiwanSource("CISA 网络安全公告","十五、科技与网络安全","https://www.cisa.gov/news-events/cybersecurity-advisories","公开官方公告","网页 / RSS","只用于有明确关联的安全事件和漏洞公告。"),
        TaiwanSource("美国国务院台湾关系资料","三、外交与国际关系","https://www.state.gov/u-s-relations-with-taiwan/","官方政策资料","网页","政策背景；按原文日期记录，不将常设政策重复当作新事件。"),
        TaiwanSource("日本防卫省统合幕僚监部","三、外交与国际关系","https://www.mod.go.jp/js/","官方公告","网页 / 文件","公开舰机活动通报，须按公告范围和时间解读。"),
        TaiwanSource("台湾陆委会","二、政治与两岸关系","https://www.mac.gov.tw/","官方政策与统计","网页 / 文件","两岸政策、交流和民意调查资料。"),
        TaiwanSource("台湾移民部门统计","十一、民众生活与社会影响","https://www.immigration.gov.tw/","官方统计","网页 / 下载","人员出入境统计通常按月或定期发布。"),
        TaiwanSource("台湾能源部门统计","八、能源与关键资源","https://www.moeaea.gov.tw/","官方统计","网页 / 下载","能源进口、发电及供应统计；库存数据公开程度有限。"),
        TaiwanSource("台湾经济部门产业统计","七、半导体与关键产业","https://www.moea.gov.tw/","官方统计","网页 / 下载","产业和生产统计；需区分总体产业数据与台海关联影响。"),
        TaiwanSource("台湾数字发展部门","九、通信与网络基础设施","https://moda.gov.tw/","官方公告与资料","网页 / 文件","海缆、通信韧性及资安相关公开信息。"),

        TaiwanSource("台湾能源署：天然气供需月资料","八、能源与关键资源","https://www.moeaea.gov.tw/ECW/populace/opendata/wHandOpenData_File.ashx?set_id=135","政府开放数据 / 免费","CSV","官方月度天然气供需统计；统计滞后，作为能源安全基线，不代表实时供应。"),
        TaiwanSource("台湾能源署：LNG进口来源月资料","八、能源与关键资源","https://www.moeaea.gov.tw/ECW/populace/opendata/wHandOpenData_File.ashx?set_id=239","政府开放数据 / 免费","CSV","按来源国统计LNG进口量；按月更新，不等于LNG船舶实时到港。"),
        TaiwanSource("台湾能源署：月发电量统计","八、能源与关键资源","https://www.moeaea.gov.tw/ECW/populace/opendata/wHandOpenData_File.ashx?set_id=171","政府开放数据 / 免费","CSV","按发电类型统计月发电量；只作能源供应背景基线。"),
        TaiwanSource("台湾民航局：国际及两岸定期航线载客率","五、航空与空中交通","https://www.caa.gov.tw/FileAtt.ashx?id=30678&lang=1","政府开放数据 / 免费","CSV文件","月度历史数据；官方数据集资源字段标示Name、Version、Time、Path，需核验文件内层结构后再自动解析。"),
        TaiwanSource("台湾民航局：机场国际、两岸与国内航线运营量","五、航空与空中交通","https://www.caa.gov.tw/FileAtt.ashx?id=30682&lang=1","政府开放数据 / 免费","CSV文件","机场运营量月度数据；保留国际、两岸、国内分类及统计口径。"),
        TaiwanSource("台湾陆委会：两岸贸易统计","六、经济、贸易与金融","https://www.mac.gov.tw/big5/data/CSESM/32.zip","政府公开统计 / 免费","ZIP档案","两岸经济统计月报历史资料；压缩包尚未接入自动解析，不能标记为实时接口。"),
        TaiwanSource("台湾海关：进口大陆及香港主要货品","六、经济、贸易与金融","https://openapi.mof.gov.tw/OAM/swagger-ui.html","政府开放API目录","OAS / API","可按商品分类查询进口统计；需先确定具体接口与参数，不把普通海关总额当成两岸贸易。"),
        TaiwanSource("台湾海关：进出口总额统计","六、经济、贸易与金融","https://opendata.customs.gov.tw/data/6053/csv.csv","政府开放数据 / 免费","CSV","全国进出口月度总额，仅作宏观背景；不直接代表两岸贸易。"),
        TaiwanSource("美国国防部 DVIDS：官方新闻 RSS","三、外交与国际关系","https://www.dvidshub.net/rss/news","公开 RSS / 免费","RSS 2.0","仅保留印太、台湾、日本、菲律宾、关岛、太平洋及相关演训关键词；新闻不是实时兵力位置。"),
        TaiwanSource("CISA：工业控制系统安全公告 CSAF","九、通信与网络基础设施","https://raw.githubusercontent.com/cisagov/CSAF/develop/csaf_files/OT/white/changes.csv","公开数据 / 免费","CSV + CSAF JSON","解析最新公告的漏洞编号、受影响行业和发布日期；属于漏洞暴露面基线，不代表发生了针对台湾的攻击。"),
        TaiwanSource("The Reporter：日本防卫省舰机轨迹","一、军事与安全","https://pla-tracker.twreporter.org/api/v1/japan/days.json","公开 API / CC BY 4.0","GeoJSON + JSON","将日本统合幕僚监部公开报告结构化为舰机轨迹；覆盖取决于公开报告，不等于实时全量监视。"),
        TaiwanSource("The Reporter：中国海警、执法船及演习相关民船","四、海上交通与航运","https://pla-tracker.twreporter.org/api/v1/ships/index.json","公开 API / CC BY 4.0","GeoJSON","按已识别船舶集合提供前一日 AIS 轨迹；不是所有台海船舶，也不等于完整海上民兵名册。"),
        TaiwanSource("The Reporter：海底电缆附近低速徘徊船舶","九、通信与网络基础设施","https://pla-tracker.twreporter.org/api/v1/submarinecable-ships/index.json","公开 API / CC BY 4.0","GeoJSON","每日提供海缆附近船舶轨迹；接近或低速徘徊不等于破坏行为，需独立核验。"),
        TaiwanSource("The Reporter：Sentinel-2 未匹配 AIS 船舶检测","十、地理空间与卫星遥感","https://pla-tracker.twreporter.org/api/v1/darkships/index.json","公开 API / CC BY 4.0","GeoJSON","卫星检测与 AIS 不匹配的船舶点位；受卫星过境、云量和光学条件影响，不代表军用或违法船舶。"),
    )
}
