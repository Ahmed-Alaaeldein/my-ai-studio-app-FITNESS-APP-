package com.example.targets.domain

import org.json.JSONObject

object ReferenceValuesParser {

    fun parse(jsonString: String?): ReferenceValuesData {
        if (jsonString.isNullOrBlank()) {
            return ReferenceValuesData()
        }
        return try {
            val root = JSONObject(jsonString)
            val version = root.optInt("version", 1)
            val source = root.optString("source", "")

            val bands = mutableListOf<String>()
            val bandsArray = root.optJSONArray("bands")
            if (bandsArray != null) {
                for (i in 0 until bandsArray.length()) {
                    bands.add(bandsArray.getString(i))
                }
            }

            // Nutrients
            val nutrientsMap = mutableMapOf<String, ReferenceNutrient>()
            val nutrientsObj = root.optJSONObject("nutrients")
            if (nutrientsObj != null) {
                val keys = nutrientsObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val nObj = nutrientsObj.getJSONObject(key)
                    val type = nObj.optString("type", "none")
                    val note = nObj.optString("note", "")
                    val ulName = if (nObj.has("ulName") && !nObj.isNull("ulName")) nObj.getString("ulName") else null
                    val ulScope = if (nObj.has("ulScope") && !nObj.isNull("ulScope")) nObj.getString("ulScope") else null

                    val maleValues = parseBandMap(nObj.optJSONObject("M"))
                    val femaleValues = parseBandMap(nObj.optJSONObject("F"))
                    val maleUl = if (nObj.has("ulM") && !nObj.isNull("ulM")) parseBandMap(nObj.optJSONObject("ulM")) else null
                    val femaleUl = if (nObj.has("ulF") && !nObj.isNull("ulF")) parseBandMap(nObj.optJSONObject("ulF")) else null

                    nutrientsMap[key] = ReferenceNutrient(
                        key = key,
                        type = type,
                        maleValues = maleValues,
                        femaleValues = femaleValues,
                        maleUl = maleUl,
                        femaleUl = femaleUl,
                        ulName = ulName,
                        ulScope = ulScope,
                        note = note
                    )
                }
            }

            // Macro
            val macroObj = root.optJSONObject("macro")
            val macro = if (macroObj != null) {
                val pRdaMap = mutableMapOf<String, Double>()
                val pRdaObj = macroObj.optJSONObject("protein_rda_g_per_kg")
                if (pRdaObj != null) {
                    val pKeys = pRdaObj.keys()
                    while (pKeys.hasNext()) {
                        val pk = pKeys.next()
                        pRdaMap[pk] = pRdaObj.getDouble(pk)
                    }
                }
                val amdrObj = macroObj.optJSONObject("amdr_percent_energy")
                val amdr1418 = parseAmdrMap(amdrObj?.optJSONObject("14-18"))
                val amdrAdult = parseAmdrMap(amdrObj?.optJSONObject("adult"))
                val mNote = macroObj.optString("note", "")
                MacroReference(
                    proteinRdaGPerKg = pRdaMap,
                    amdr1418 = amdr1418,
                    amdrAdult = amdrAdult,
                    note = mNote
                )
            } else {
                MacroReference(emptyMap(), emptyMap(), emptyMap(), "")
            }

            // Amino acid RDA
            val aminoMap = mutableMapOf<String, Double>()
            val aminoObj = root.optJSONObject("aminoAcidRdaMgPerKg")
            if (aminoObj != null) {
                val aKeys = aminoObj.keys()
                while (aKeys.hasNext()) {
                    val ak = aKeys.next()
                    aminoMap[ak] = aminoObj.getDouble(ak)
                }
            }

            // Amino acid pairs
            val pairMap = mutableMapOf<String, Double>()
            val pairObj = root.optJSONObject("aminoAcidPairsMgPerKg")
            if (pairObj != null) {
                val pKeys = pairObj.keys()
                while (pKeys.hasNext()) {
                    val pk = pKeys.next()
                    pairMap[pk] = pairObj.getDouble(pk)
                }
            }

            // No reference values
            val noRefSet = mutableSetOf<String>()
            val noRefArray = root.optJSONArray("noReferenceValue")
            if (noRefArray != null) {
                for (i in 0 until noRefArray.length()) {
                    noRefSet.add(noRefArray.getString(i))
                }
            }

            ReferenceValuesData(
                version = version,
                source = source,
                bands = bands,
                nutrients = nutrientsMap,
                macro = macro,
                aminoAcidRdaMgPerKg = aminoMap,
                aminoAcidPairsMgPerKg = pairMap,
                noReferenceValue = noRefSet
            )
        } catch (e: Exception) {
            ReferenceValuesData()
        }
    }

    private fun parseBandMap(obj: JSONObject?): Map<String, Double?> {
        if (obj == null) return emptyMap()
        val result = mutableMapOf<String, Double?>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (obj.isNull(key)) {
                result[key] = null
            } else {
                result[key] = obj.optDouble(key)
            }
        }
        return result
    }

    private fun parseAmdrMap(obj: JSONObject?): Map<String, List<Double>> {
        if (obj == null) return emptyMap()
        val result = mutableMapOf<String, List<Double>>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val arr = obj.optJSONArray(key)
            if (arr != null && arr.length() >= 2) {
                result[key] = listOf(arr.getDouble(0), arr.getDouble(1))
            }
        }
        return result
    }
}
