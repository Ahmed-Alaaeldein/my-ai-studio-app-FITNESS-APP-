package com.example.targets.domain

import org.json.JSONArray
import org.json.JSONObject

object TargetStorageParser {

    fun serialize(data: TargetStorageData): String {
        val root = JSONObject()

        // Macro
        val macroObj = JSONObject()
        macroObj.put("mode", data.macro.mode.name)
        macroObj.put("proteinCustom", data.macro.proteinCustom)
        if (data.macro.proteinValue != null) {
            macroObj.put("proteinValue", data.macro.proteinValue)
        }
        macroObj.put("proteinUnitIsGrams", data.macro.proteinUnitIsGrams)
        macroObj.put("fatPercent", data.macro.fatPercent)
        macroObj.put("gramsProtein", data.macro.gramsModeValues.proteinG)
        macroObj.put("gramsCarbs", data.macro.gramsModeValues.carbsG)
        macroObj.put("gramsFat", data.macro.gramsModeValues.fatG)
        root.put("macro", macroObj)

        // Highlighted
        val hlArray = JSONArray()
        data.highlighted.forEach { hlArray.put(it) }
        root.put("highlighted", hlArray)

        // Nutrients
        val nutrientsObj = JSONObject()
        data.nutrients.forEach { (key, setting) ->
            val nObj = JSONObject()
            nObj.put("targetCustom", setting.targetCustom)
            if (setting.target != null) nObj.put("target", setting.target)
            nObj.put("maxCustom", setting.maxCustom)
            if (setting.max != null) nObj.put("max", setting.max)
            nObj.put("visible", setting.visible)
            nutrientsObj.put(key, nObj)
        }
        root.put("nutrients", nutrientsObj)

        return root.toString()
    }

    fun parse(jsonString: String?): TargetStorageData {
        if (jsonString.isNullOrBlank()) {
            return TargetStorageData()
        }
        return try {
            val root = JSONObject(jsonString)

            // Macro
            val macroObj = root.optJSONObject("macro")
            val macroSettings = if (macroObj != null) {
                val modeStr = macroObj.optString("mode", MacroMode.PERCENT.name)
                val mode = try {
                    MacroMode.valueOf(modeStr)
                } catch (e: Exception) {
                    MacroMode.PERCENT
                }
                val proteinCustom = macroObj.optBoolean("proteinCustom", false)
                val proteinValue = if (macroObj.has("proteinValue") && !macroObj.isNull("proteinValue")) {
                    macroObj.getDouble("proteinValue")
                } else null
                val proteinUnitIsGrams = macroObj.optBoolean("proteinUnitIsGrams", false)
                val fatPercent = macroObj.optDouble("fatPercent", 30.0)
                val gP = macroObj.optDouble("gramsProtein", 56.0)
                val gC = macroObj.optDouble("gramsCarbs", 329.0)
                val gF = macroObj.optDouble("gramsFat", 73.33)
                MacroTargetSettings(
                    mode = mode,
                    proteinCustom = proteinCustom,
                    proteinValue = proteinValue,
                    proteinUnitIsGrams = proteinUnitIsGrams,
                    fatPercent = fatPercent,
                    gramsModeValues = GramsMacros(proteinG = gP, carbsG = gC, fatG = gF)
                )
            } else {
                MacroTargetSettings()
            }

            // Highlighted
            val hlArray = root.optJSONArray("highlighted")
            val highlighted = if (hlArray != null && hlArray.length() > 0) {
                val list = mutableListOf<String>()
                for (i in 0 until hlArray.length()) {
                    list.add(hlArray.getString(i))
                }
                list.take(8)
            } else {
                TargetStorageData().highlighted
            }

            // Nutrients
            val nutrientsObj = root.optJSONObject("nutrients")
            val nutrients = mutableMapOf<String, NutrientTargetSetting>()
            if (nutrientsObj != null) {
                val keys = nutrientsObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val nObj = nutrientsObj.getJSONObject(key)
                    val targetCustom = nObj.optBoolean("targetCustom", false)
                    val target = if (nObj.has("target") && !nObj.isNull("target")) {
                        nObj.getDouble("target")
                    } else null
                    val maxCustom = nObj.optBoolean("maxCustom", false)
                    val max = if (nObj.has("max") && !nObj.isNull("max")) {
                        nObj.getDouble("max")
                    } else null
                    val visible = nObj.optBoolean("visible", true)
                    nutrients[key] = NutrientTargetSetting(
                        key = key,
                        targetCustom = targetCustom,
                        target = target,
                        maxCustom = maxCustom,
                        max = max,
                        visible = visible
                    )
                }
            }

            TargetStorageData(
                macro = macroSettings,
                highlighted = highlighted,
                nutrients = nutrients
            )
        } catch (e: Exception) {
            TargetStorageData()
        }
    }
}
