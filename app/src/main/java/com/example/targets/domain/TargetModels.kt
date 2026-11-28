package com.example.targets.domain

enum class MacroMode {
    PERCENT,
    GRAMS
}

data class ReferenceNutrient(
    val key: String,
    val type: String, // "RDA", "AI", "none"
    val maleValues: Map<String, Double?>,
    val femaleValues: Map<String, Double?>,
    val maleUl: Map<String, Double?>?,
    val femaleUl: Map<String, Double?>?,
    val ulName: String?, // "UL", "CDRR", null
    val ulScope: String?, // "supplement_only", "preformed_vitamin_A", null
    val note: String
)

data class MacroReference(
    val proteinRdaGPerKg: Map<String, Double>,
    val amdr1418: Map<String, List<Double>>,
    val amdrAdult: Map<String, List<Double>>,
    val note: String
)

data class ReferenceValuesData(
    val version: Int = 1,
    val source: String = "",
    val bands: List<String> = emptyList(),
    val nutrients: Map<String, ReferenceNutrient> = emptyMap(),
    val macro: MacroReference = MacroReference(emptyMap(), emptyMap(), emptyMap(), ""),
    val aminoAcidRdaMgPerKg: Map<String, Double> = emptyMap(),
    val aminoAcidPairsMgPerKg: Map<String, Double> = emptyMap(),
    val noReferenceValue: Set<String> = emptySet()
)

data class NutrientCatalogItem(
    val key: String,
    val name: String,
    val unit: String,
    val group: String, // General, Vitamins, Minerals, Carbohydrates, Lipids, Protein
    val hasData: Boolean,
    val displayOrder: Int,
    val note: String? = null
)

data class NutrientTargetSetting(
    val key: String,
    val targetCustom: Boolean = false,
    val target: Double? = null,
    val maxCustom: Boolean = false,
    val max: Double? = null,
    val visible: Boolean = true
)

data class GramsMacros(
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double
)

data class MacroTargetSettings(
    val mode: MacroMode = MacroMode.PERCENT,
    val proteinCustom: Boolean = false,
    val proteinValue: Double? = null,
    val proteinUnitIsGrams: Boolean = false,
    val fatPercent: Double = 30.0,
    val gramsModeValues: GramsMacros = GramsMacros(proteinG = 56.0, carbsG = 329.0, fatG = 73.33)
)

enum class MacroType {
    PROTEIN,
    CARBS,
    FAT
}

data class AmdrWarning(
    val macro: MacroType,
    val isBelow: Boolean,
    val minPercent: Double,
    val maxPercent: Double,
    val currentPercent: Double
)

data class MacroCalculationResult(
    val proteinGrams: Double,
    val proteinPercent: Double,
    val carbsGrams: Double,
    val carbsPercent: Double,
    val fatGrams: Double,
    val fatPercent: Double,
    val totalCalories: Double,
    val targetCalories: Double,
    val isProteinCustom: Boolean,
    val amdrWarnings: List<AmdrWarning>,
    val isCarbsBelowRda: Boolean,
    val carbsRdaGrams: Double
)

data class NutrientDefaultResult(
    val defaultTarget: Double?,
    val defaultMax: Double?,
    val targetType: String?, // "RDA", "AI", null
    val maxName: String?, // "UL", "CDRR", null
    val ulScope: String?,
    val band: String?,
    val note: String
)

data class TargetStorageData(
    val macro: MacroTargetSettings = MacroTargetSettings(),
    val highlighted: List<String> = listOf(
        "fiber_g",
        "iron_mg",
        "magnesium_mg",
        "vitamin_a_ug",
        "vitamin_c_mg",
        "vitamin_b12_ug",
        "folate_ug",
        "potassium_mg"
    ),
    val nutrients: Map<String, NutrientTargetSetting> = emptyMap()
)

enum class NutrientStatus {
    BELOW_TARGET,
    MET,
    OVER_MAX,
    NO_TARGET
}

data class NutrientEvaluation(
    val status: NutrientStatus,
    val percent: Double?,
    val isMinimum: Boolean
)

