package com.atlasosint.app

/**
 * Official RSS subscriptions published by VOA Chinese at https://www.voachinese.com/rssfeeds.
 * Keep this list shared by foreground and background refresh to avoid source drift.
 */
internal object VoARssFeeds {
    val urls = listOf(
        "https://www.voachinese.com/api/zm_yql-vomx-tpeybti", // 新闻
        "https://www.voachinese.com/api/zgrqqyl-vomx-tpe-tiqt", // 编辑推荐
        "https://www.voachinese.com/api/zj_yql-vomx-tpebbtq", // 国会报道
        "https://www.voachinese.com/api/zovqqvl-vomx-tpepqpqr", // 美国移民/难民议题
        "https://www.voachinese.com/api/zivyml-vomx-tpemqu_", // 台湾
        "https://www.voachinese.com/api/zmyytl-vomx-tpeyrur", // 港澳
        "https://www.voachinese.com/api/z_vyvl-vomx-tpevqut", // 军事
        "https://www.voachinese.com/api/zoyy_l-vomx-tpepruy", // 生态环境
        "https://www.voachinese.com/api/zutpqvl-vomx-tpegoyqt", // 人权·法律·宗教
        "https://www.voachinese.com/api/ztg_qtl-vomx-tpekmtqr", // 科技·教育·文化·娱乐·体育·健康
        "https://www.voachinese.com/api/zurpqtl-vomx-tpegt_qv", // G20峰会
        "https://www.voachinese.com/api/zu_tqyl-vomx-tpegbkqv", // 揭谎频道
        "https://www.voachinese.com/api/zgtqovl-vomx-tpe-opot", // 2026年世界杯
        "https://www.voachinese.com/api/z_u-ml-vomx-tpeviqq_", // 美国之音专访
        "https://www.voachinese.com/api/zjjtpl-vomx-tpeb_gm", // 台海两岸关系
        "https://www.voachinese.com/api/zbttml-vomx-tpeqigy", // 南中国海争端
        "https://www.voachinese.com/api/z_prqyl-vomx-tpevjoqv", // 乌克兰局势
        "https://www.voachinese.com/api/zq_gqrl-vomx-tpeib-qq", // 难民问题
        "https://www.voachinese.com/api/zru_qil-vomx-tpeoitqm", // 美中峰会
        "https://www.voachinese.com/api/zibtvl-vomx-tpemvgr", // 新疆
        "https://www.voachinese.com/api/zt--qrl-vomx-tpekyqoq", // 西藏
        "https://www.voachinese.com/api/zjutrl-vomx-tpebigo", // 朝鲜半岛局势
        "https://www.voachinese.com/api/zvvyrl-vomx-tpeuquq", // VOA卫视
        "https://www.voachinese.com/api/z-yqopl-vomx-tperqpo_", // VOA今日焦点
        "https://www.voachinese.com/api/zoomqrl-vomx-tpepkyqr", // 鹰与盾
        "https://www.voachinese.com/api/zp_yrl-vomx-tpe_bto", // 新闻及采访音频
        "https://www.voachinese.com/api/zviqoyl-vomx-tpeugiov", // 美国之音中文广播
        "https://www.voachinese.com/api/zbyqoml-vomx-tpeqqpoy", // VOA今日焦点音频
        "https://www.voachinese.com/api/ziq-qql-vomx-tpemuroi" // 原声带
    )
}
