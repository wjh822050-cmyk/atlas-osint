package com.atlasosint.app.domain.classification

/**
 * A reusable subject domain. Categories form a tree and can be extended at runtime.
 * Publisher/source identity is deliberately kept separate from content categories.
 */
data class DomainCategory(
    val id: String,
    val name: String,
    val description: String,
    val parentId: String? = null,
    val isBuiltIn: Boolean = false
)

data class CategoryAssignment(
    val categoryId: String,
    val confidence: Float,
    val evidence: String
) {
    init {
        require(confidence in 0f..1f)
        require(evidence.isNotBlank())
    }
}

data class ClassifiedMaterial(
    val materialId: String,
    val assignments: List<CategoryAssignment>,
    val status: ClassificationStatus,
    val assessedTextFingerprint: String? = null
)

enum class ClassificationStatus {
    CLASSIFIED,
    NEEDS_REVIEW
}

/**
 * Registry operations are pure domain rules; persistence is supplied by a later layer.
 */
class DomainCategoryRegistry(initial: List<DomainCategory> = builtInCategories()) {
    private val categories = initial.associateBy { it.id }.toMutableMap()

    fun all(): List<DomainCategory> = categories.values.sortedWith(
        compareBy<DomainCategory> { it.parentId ?: "" }.thenBy { it.name }
    )

    fun find(id: String): DomainCategory? = categories[id]

    fun childrenOf(parentId: String?): List<DomainCategory> =
        categories.values.filter { it.parentId == parentId }.sortedBy { it.name }

    fun add(category: DomainCategory) {
        require(category.id.isNotBlank())
        require(category.name.isNotBlank())
        require(category.description.isNotBlank())
        require(category.id !in categories) { "Category id already exists: ${category.id}" }
        category.parentId?.let { parent ->
            require(parent in categories) { "Parent category does not exist: $parent" }
        }
        require(categories.values.none {
            it.parentId == category.parentId && it.name.equals(category.name, ignoreCase = true)
        }) { "A category with this name already exists under the same parent" }
        categories[category.id] = category
    }

    fun matchingChildren(parentId: String?, candidateName: String): List<DomainCategory> {
        val normalized = candidateName.trim().lowercase()
        if (normalized.isEmpty()) return emptyList()
        return childrenOf(parentId).filter { it.name.trim().lowercase() == normalized }
    }

    companion object {
        fun builtInCategories(): List<DomainCategory> = listOf(
            DomainCategory("politics_governance", "政治与治理", "政权、政府决策、选举、政党、公共政策与政治制度。", isBuiltIn = true),
            DomainCategory("diplomacy_international", "外交与国际关系", "国家关系、外交谈判、国际组织、多边机制与国际制裁。", isBuiltIn = true),
            DomainCategory("military_security", "军事与安全", "战争、武装冲突、军队、国防、军工与国家安全。", isBuiltIn = true),
            DomainCategory("law_justice", "司法与法治", "法律、法院、检察、执法、司法判决与国际法。", isBuiltIn = true),
            DomainCategory("economy_finance", "经济与金融", "宏观经济、货币、财政、贸易、金融市场与债务。", isBuiltIn = true),
            DomainCategory("business_industry", "企业与产业", "企业经营、产业链、制造业、市场竞争与商业活动。", isBuiltIn = true),
            DomainCategory("science_technology", "科学与技术", "基础科学、人工智能、芯片、航天、生物技术与技术进展。", isBuiltIn = true),
            DomainCategory("energy_resources", "能源与资源", "石油、天然气、电力、核能、矿产与关键资源。", isBuiltIn = true),
            DomainCategory("cyber_information", "网络与信息", "网络安全、网络行动、信息战、平台治理与通信。", isBuiltIn = true),
            DomainCategory("society_demographics", "社会与人口", "社会运动、人口变化、教育、就业与公共舆论。", isBuiltIn = true),
            DomainCategory("public_health", "公共卫生", "疫情、医疗体系、药品与卫生政策。", isBuiltIn = true),
            DomainCategory("environment_climate", "环境与气候", "气候变化、污染、生态与自然灾害。", isBuiltIn = true),
            DomainCategory("infrastructure_transport", "基础设施与交通", "交通运输、港口、铁路、航空与关键基础设施。", isBuiltIn = true),
            DomainCategory("history_disputes", "历史与历史争议", "历史事件、历史责任、历史争议、纪念与档案。", isBuiltIn = true)
        )
    }
}
