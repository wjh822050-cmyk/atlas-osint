package com.atlasosint.app

/**
 * NTD collection scope is driven by intelligence requirements, not by the
 * publisher's full catalogue. Only items with an explicit topical signal
 * enter the local timeline. This is a transparent ruleset, not an AI claim.
 */
object NtdIntelligenceScope {
    private val requirementTerms = listOf(
        // CCP leadership, party politics and decision-making
        listOf("中共", "共产党", "中央政治局", "政治局常委", "习近平", "中共中央", "党代会",
            "ccp", "chinese communist party", "politburo", "xi jinping", "party leadership",
            "parti communiste chinois", "中国共産党", "중국공산당", "коммунистическая партия китая"),
        // Government policy, governance and state institutions
        listOf("国务院", "政府政策", "国家政策", "人大常委会", "政府治理", "政策法规", "行政命令",
            "government policy", "state policy", "china's policy", "chinese government",
            "politique gouvernementale", "政府政策", "정부 정책", "государственная политика"),
        // Military, defence, intelligence and national security
        listOf("解放军", "中国军队", "军事", "国防", "军演", "导弹", "核武", "军工", "国安",
            "人民解放军", "pla", "military", "defense", "defence", "missile", "nuclear weapons",
            "military exercise", "national security", "renseignement", "自衛隊", "인민해방군",
            "военные", "армия китая"),
        // Social stability, protests and major incidents
        listOf("群体事件", "大规模抗议", "示威", "维稳", "社会稳定", "骚乱", "罢工", "社会事件",
            "mass protest", "protest in china", "civil unrest", "social stability", "riot",
            "manifestation", "抗議", "시위", "протест", "biểu tình"),
        // Economy, finance and systemic risk
        listOf("金融风险", "金融危机", "债务危机", "经济危机", "房地产危机", "银行挤兑", "资本外流",
            "经济制裁", "人民币", "中国经济", "经济数据", "金融监管",
            "financial crisis", "systemic risk", "banking crisis", "capital flight", "china economy",
            "economic sanctions", "yuan", "renminbi", "crise financière", "中国経済",
            "중국 경제", "китайская экономика"),
        // Foreign policy, diplomacy and strategic activity
        listOf("中国外交", "对外政策", "外交部", "中美关系", "中俄关系", "一带一路", "海外影响力",
            "foreign policy", "china diplomacy", "china-us relations", "china-russia relations",
            "beijing's strategy", "belt and road", "diplomatie chinoise", "外交政策",
            "внешняя политика китая"),
        // Human rights, courts, repression and social control
        listOf("人权", "政治犯", "良心犯", "迫害", "强迫劳动", "司法", "法院", "判刑", "监控",
            "审查制度", "宗教自由", "任意拘押", "human rights", "political prisoner", "forced labor",
            "judiciary", "court ruling", "surveillance", "censorship", "arbitrary detention",
            "droits humains", "人権", "인권", "права человека"),
        // Taiwan Strait and cross-strait security
        listOf("台湾海峡", "台海", "两岸关系", "对台政策", "台独", "统一台湾", "台湾国防",
            "taiwan strait", "cross-strait", "taiwan security", "taiwan defence", "taiwan independence",
            "détroit de taiwan", "台湾海峡", "대만 해협", "тайваньский пролив")
    )

    fun isRelevant(title: String, description: String): Boolean {
        val text = (title + " " + description)
            .lowercase()
            .replace(Regex("\\s+"), " ")
        if (text.isBlank()) return false
        return requirementTerms.any { group -> group.any { term -> text.contains(term.lowercase()) } }
    }
}
