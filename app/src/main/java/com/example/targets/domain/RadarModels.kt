package com.example.targets.domain

enum class RadarAxisState {
    VALUE,
    NOT_REPORTED,
    PARTIAL,
    NO_TARGET,
    OVER_MAX
}

data class RadarAxis(
    val key: String,
    val name: String,
    val percentOfTarget: Double?,
    val rawAmount: Double,
    val targetAmount: Double?,
    val unit: String,
    val state: RadarAxisState,
    val isCdrr: Boolean = false,
    val maxAmount: Double? = null
)

sealed interface RadarChartData {
    object NotEnoughAxes : RadarChartData
    data class EmptyDay(val axes: List<RadarAxis>) : RadarChartData
    data class Ready(val axes: List<RadarAxis>) : RadarChartData
}
