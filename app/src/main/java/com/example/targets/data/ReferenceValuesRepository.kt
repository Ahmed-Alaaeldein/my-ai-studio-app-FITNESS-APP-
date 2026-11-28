package com.example.targets.data

import android.content.Context
import android.util.Log
import com.example.targets.domain.NutrientCatalogItem
import com.example.targets.domain.ReferenceValuesData
import com.example.targets.domain.ReferenceValuesParser
import org.json.JSONObject

interface ReferenceValuesRepository {
    fun getReferenceValues(): ReferenceValuesData
    fun getNutrientCatalog(): List<NutrientCatalogItem>
    fun isReferenceDataAvailable(): Boolean
}

class DefaultReferenceValuesRepository(
    private val context: Context
) : ReferenceValuesRepository {

    private var cachedRefData: ReferenceValuesData? = null
    private var cachedCatalog: List<NutrientCatalogItem>? = null

    override fun isReferenceDataAvailable(): Boolean {
        return getReferenceValues().nutrients.isNotEmpty()
    }

    override fun getReferenceValues(): ReferenceValuesData {
        cachedRefData?.let { return it }
        val ref = loadReferenceValues()
        cachedRefData = ref
        return ref
    }

    override fun getNutrientCatalog(): List<NutrientCatalogItem> {
        cachedCatalog?.let { return it }
        val catalog = loadCatalog()
        cachedCatalog = catalog
        return catalog
    }

    private fun loadReferenceValues(): ReferenceValuesData {
        return try {
            val jsonString = context.assets.open("reference/reference_values.json")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            ReferenceValuesParser.parse(jsonString)
        } catch (e: Exception) {
            Log.e("RefValuesRepo", "Error reading reference_values.json", e)
            ReferenceValuesData()
        }
    }

    private fun loadCatalog(): List<NutrientCatalogItem> {
        return try {
            val jsonString = context.assets.open("foodsdata/nutrients.json")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(jsonString)
            val orderArray = root.getJSONArray("order")
            val list = mutableListOf<NutrientCatalogItem>()
            for (i in 0 until orderArray.length()) {
                val obj = orderArray.getJSONObject(i)
                val key = obj.getString("key")
                val name = obj.getString("name")
                val unit = obj.getString("unit")
                val group = obj.getString("group")
                val hasData = obj.optBoolean("hasData", false)
                val note = if (obj.has("note") && !obj.isNull("note")) obj.getString("note") else null
                list.add(
                    NutrientCatalogItem(
                        key = key,
                        name = name,
                        unit = unit,
                        group = group,
                        hasData = hasData,
                        displayOrder = i + 1,
                        note = note
                    )
                )
            }
            list
        } catch (e: Exception) {
            Log.e("RefValuesRepo", "Error reading nutrients.json", e)
            emptyList()
        }
    }
}
