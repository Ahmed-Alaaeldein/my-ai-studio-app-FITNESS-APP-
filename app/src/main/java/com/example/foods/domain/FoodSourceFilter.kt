package com.example.foods.domain

data class FoodSourceCount(
    val source: String,
    val count: Int
)

data class SourceMenuItem(
    val key: String,
    val displayNameKey: String,
    val count: Int?
)

data class SearchRoutingDecision(
    val queryCustom: Boolean,
    val queryDefault: Boolean,
    val defaultSourceKey: String?,
    val listAllCustomWhenBlank: Boolean = false
)

object FoodSourceFilterLogic {
    const val FILTER_ALL = "ALL"
    const val FILTER_CUSTOM = "CUSTOM"

    fun decideSearchRouting(selectedFilter: String?, query: String): SearchRoutingDecision {
        val filter = selectedFilter?.trim()?.takeIf { it.isNotEmpty() } ?: FILTER_ALL
        val isBlankQuery = query.trim().isEmpty()

        return when {
            filter.equals(FILTER_ALL, ignoreCase = true) -> {
                SearchRoutingDecision(
                    queryCustom = !isBlankQuery,
                    queryDefault = true,
                    defaultSourceKey = null,
                    listAllCustomWhenBlank = false
                )
            }
            filter.equals(FILTER_CUSTOM, ignoreCase = true) -> {
                if (isBlankQuery) {
                    SearchRoutingDecision(
                        queryCustom = true,
                        queryDefault = false,
                        defaultSourceKey = null,
                        listAllCustomWhenBlank = true
                    )
                } else {
                    SearchRoutingDecision(
                        queryCustom = true,
                        queryDefault = false,
                        defaultSourceKey = null,
                        listAllCustomWhenBlank = false
                    )
                }
            }
            else -> {
                if (isBlankQuery) {
                    SearchRoutingDecision(
                        queryCustom = false,
                        queryDefault = false,
                        defaultSourceKey = filter,
                        listAllCustomWhenBlank = false
                    )
                } else {
                    SearchRoutingDecision(
                        queryCustom = false,
                        queryDefault = true,
                        defaultSourceKey = filter,
                        listAllCustomWhenBlank = false
                    )
                }
            }
        }
    }

    fun buildSourceMenuItems(sources: List<FoodSourceCount>, customCount: Int): List<SourceMenuItem> {
        val items = mutableListOf<SourceMenuItem>()
        items.add(SourceMenuItem(key = FILTER_ALL, displayNameKey = FILTER_ALL, count = null))

        for (source in sources) {
            items.add(SourceMenuItem(key = source.source, displayNameKey = source.source, count = source.count))
        }

        if (customCount > 0) {
            items.add(SourceMenuItem(key = FILTER_CUSTOM, displayNameKey = FILTER_CUSTOM, count = customCount))
        }

        return items
    }
}
