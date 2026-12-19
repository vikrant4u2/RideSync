package com.thinkingparts.ridesync.accessibility

import com.thinkingparts.ridesync.model.RideCategory
import com.thinkingparts.ridesync.model.RideProvider

data class ParsedFareOption(
    val category: RideCategory,
    val matchedLabel: String,
    val fareText: String,
    val fareAmountInr: Double?,
    val etaText: String?,
    val clickableNodeId: Int,
    val keywordPriority: Int = 0
)

/**
 * Extracts fares (e.g. ₹149, Rs. 149, $12.50) and ETAs (e.g. 3 min) from an app UI tree.
 */
object FareParser {

    private val fareRegex = Regex(
        pattern = """(?:₹|Rs\.?|INR|\$)\s*([0-9]+(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?)""",
        option = RegexOption.IGNORE_CASE
    )

    private val etaRegex = Regex(
        pattern = """\b([0-9]{1,2}\s*(?:min|mins|minute|minutes)(?:\s*away)?)\b""",
        option = RegexOption.IGNORE_CASE
    )

    fun extractFareText(text: String): String? =
        fareRegex.find(text)?.value?.replace(Regex("\\s+"), "")

    fun extractFareAmount(text: String): Double? {
        val rawNumber = fareRegex.find(text)?.groupValues?.getOrNull(1) ?: return null
        return rawNumber.replace(",", "").toDoubleOrNull()
    }

    fun extractEtaText(text: String): String? =
        etaRegex.find(text)?.groupValues?.getOrNull(1)?.trim()

    private val nonPassengerKeywords = listOf(
        "parcel", "send package", "send parcel", "rental", "by the hour", "courier", "intercity",
        "uber cash", "upi", "scan and pay", "credits applied", "cashback", "offer expires"
    )

    private val xlOrSuvTokenRegex = Regex("""\b(?:xl|suv|uberxl)\b""")
    private val sedanTokenRegex = Regex("""\bsedan\b""")
    private val twoWheelerTokens = listOf("2 wheeler", "2-wheeler", "two wheeler", "scooty", "moto")

    /**
     * Walks the UI tree and looks for container/row nodes that mention a ride category
     * together with a fare price.
     */
    fun findCategoryFareOptions(
        root: UiNode,
        provider: RideProvider,
        targetCategory: RideCategory
    ): List<ParsedFareOption> {
        val profile = ProviderUiProfiles.forProvider(provider)
        val keywords = profile.categoryKeywords[targetCategory].orEmpty()
        if (keywords.isEmpty()) return emptyList()

        val matches = mutableListOf<Pair<Int, ParsedFareOption>>()
        val seenNodeIds = mutableSetOf<Int>()

        fun visit(node: UiNode, inheritedClickableId: Int?) {
            val currentClickableId = if (node.isVisible && node.isClickable) node.nodeId else inheritedClickableId

            if (node.isVisible) {
                val subtree = node.subtreeText()
                val normalized = subtree.lowercase()
                val matchedIndex = keywords.indexOfFirst { normalized.contains(it) }
                val matchedKeyword = keywords.getOrNull(matchedIndex)
                val fareText = extractFareText(subtree)

                // Prefer reasonably bounded row containers rather than the entire screen root.
                if (matchedKeyword != null && fareText != null && node.children.size <= 12) {
                    val hasSubMatch = node.children.any { child ->
                        val childNorm = child.subtreeText().lowercase()
                        keywords.any { childNorm.contains(it) } && extractFareText(child.subtreeText()) != null
                    }
                    if (!hasSubMatch &&
                        !isDisqualifiedRow(normalized, targetCategory) &&
                        seenNodeIds.add(node.nodeId)
                    ) {
                        val clickableId = findBestClickableNodeId(node, inheritedClickableId)
                        matches.add(
                            matchedIndex to ParsedFareOption(
                                category = targetCategory,
                                matchedLabel = matchedKeyword.replaceFirstChar { it.uppercase() },
                                fareText = fareText,
                                fareAmountInr = extractFareAmount(fareText),
                                etaText = extractEtaText(subtree),
                                clickableNodeId = clickableId,
                                keywordPriority = matchedIndex
                            )
                        )
                        return
                    }
                }
            }

            node.children.forEach { visit(it, currentClickableId) }
        }

        visit(root, null)
        return matches.sortedBy { it.first }.map { it.second }
    }

    private fun isDisqualifiedRow(normalizedText: String, targetCategory: RideCategory): Boolean {
        if (nonPassengerKeywords.any { normalizedText.contains(it) }) return true
        if (targetCategory != RideCategory.BIKE && twoWheelerTokens.any { normalizedText.contains(it) }) {
            return true
        }
        if (targetCategory != RideCategory.SUV && xlOrSuvTokenRegex.containsMatchIn(normalizedText)) {
            return true
        }
        if (targetCategory == RideCategory.MINI && sedanTokenRegex.containsMatchIn(normalizedText)) {
            return true
        }
        return false
    }

    fun findMultiCategoryFareOptions(
        root: UiNode,
        provider: RideProvider,
        targetCategories: List<RideCategory>
    ): Map<RideCategory, ParsedFareOption> {
        return targetCategories.distinct().mapNotNull { category ->
            val best = findCategoryFareOptions(root, provider, category).firstOrNull()
                ?: return@mapNotNull null
            category to best
        }.toMap()
    }

    private fun findBestClickableNodeId(node: UiNode, inheritedClickableId: Int?): Int {
        if (node.isClickable) return node.nodeId
        return node.flatten().firstOrNull { it.isClickable }?.nodeId
            ?: inheritedClickableId
            ?: node.nodeId
    }
}
