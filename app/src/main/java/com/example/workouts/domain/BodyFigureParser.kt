package com.example.workouts.domain

import org.json.JSONArray
import org.json.JSONObject

enum class FigureGender {
    MALE,
    FEMALE
}

enum class FigureSide {
    FRONT,
    BACK
}

data class ViewBox(
    val minX: Float,
    val minY: Float,
    val width: Float,
    val height: Float
) {
    val aspectRatio: Float
        get() = if (height > 0f) width / height else 724f / 1448f
}

data class ParsedRegion(
    val slug: String,
    val leftPaths: List<String>,
    val rightPaths: List<String>,
    val commonPaths: List<String>
) {
    val allPaths: List<String>
        get() = leftPaths + rightPaths + commonPaths
}

data class ParsedFigure(
    val gender: FigureGender,
    val side: FigureSide,
    val viewBox: ViewBox,
    val regions: List<ParsedRegion>,
    val isStub: Boolean = false
)

sealed class BodyFigureParseResult {
    data class Success(val figure: ParsedFigure) : BodyFigureParseResult()
    data class MalformedJson(val message: String) : BodyFigureParseResult()
    data class MissingViewBox(val message: String) : BodyFigureParseResult()
    data class EmptyRegions(val message: String) : BodyFigureParseResult()
}

/**
 * Pure JSON parser for body figure geometry. Never throws an unhandled exception.
 */
fun parseBodyFigure(json: String): BodyFigureParseResult {
    if (json.isBlank()) {
        return BodyFigureParseResult.MalformedJson("JSON string is empty or blank")
    }

    val root = try {
        JSONObject(json)
    } catch (e: Exception) {
        return BodyFigureParseResult.MalformedJson("Failed to parse JSON: ${e.message}")
    }

    val genderStr = root.optString("gender", "male")
    val gender = if (genderStr.equals("female", ignoreCase = true)) FigureGender.FEMALE else FigureGender.MALE

    val sideStr = root.optString("side", "front")
    val side = if (sideStr.equals("back", ignoreCase = true)) FigureSide.BACK else FigureSide.FRONT

    val viewBoxStr = root.optString("viewBox", "").trim()
    if (viewBoxStr.isEmpty()) {
        return BodyFigureParseResult.MissingViewBox("Missing or empty viewBox attribute")
    }

    val viewBoxTokens = viewBoxStr.split("\\s+".toRegex())
    if (viewBoxTokens.size != 4) {
        return BodyFigureParseResult.MissingViewBox("Invalid viewBox format: expected 4 space-separated numbers, got '$viewBoxStr'")
    }

    val minX = viewBoxTokens[0].toFloatOrNull()
    val minY = viewBoxTokens[1].toFloatOrNull()
    val width = viewBoxTokens[2].toFloatOrNull()
    val height = viewBoxTokens[3].toFloatOrNull()

    if (minX == null || minY == null || width == null || height == null || width <= 0f || height <= 0f) {
        return BodyFigureParseResult.MissingViewBox("Invalid viewBox numeric values: '$viewBoxStr'")
    }

    val viewBox = ViewBox(minX, minY, width, height)

    val regionsArray = root.optJSONArray("regions")
    if (regionsArray == null || regionsArray.length() == 0) {
        return BodyFigureParseResult.EmptyRegions("Regions array is missing or empty")
    }

    val parsedRegions = mutableListOf<ParsedRegion>()
    for (i in 0 until regionsArray.length()) {
        val regionObj = regionsArray.optJSONObject(i) ?: continue
        val slug = regionObj.optString("slug", "").trim()
        if (slug.isEmpty()) continue

        val leftList = parseStringList(regionObj.optJSONArray("left"))
        val rightList = parseStringList(regionObj.optJSONArray("right"))
        val commonList = parseStringList(regionObj.optJSONArray("common"))

        parsedRegions.add(
            ParsedRegion(
                slug = slug,
                leftPaths = leftList,
                rightPaths = rightList,
                commonPaths = commonList
            )
        )
    }

    if (parsedRegions.isEmpty()) {
        return BodyFigureParseResult.EmptyRegions("No valid regions found in regions array")
    }

    val isStub = root.optBoolean("stub", false)

    return BodyFigureParseResult.Success(
        ParsedFigure(
            gender = gender,
            side = side,
            viewBox = viewBox,
            regions = parsedRegions,
            isStub = isStub
        )
    )
}

private fun parseStringList(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    val list = mutableListOf<String>()
    for (i in 0 until array.length()) {
        val str = array.optString(i, "")
        if (str.isNotBlank()) {
            list.add(SvgArcNormalizer.normalizeArcFlags(str))
        }
    }
    return list
}
