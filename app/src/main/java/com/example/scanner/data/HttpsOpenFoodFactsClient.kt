package com.example.scanner.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import javax.net.ssl.HttpsURLConnection

data class OpenFoodFactsHttpResponse(
    val statusCode: Int,
    val body: String,
    val locationHeader: String? = null
)

fun interface OpenFoodFactsHttpTransport {
    fun get(url: String, headers: Map<String, String>): OpenFoodFactsHttpResponse
}

class HttpsUrlConnectionTransport(
    private val connectTimeoutMs: Int = HttpsOpenFoodFactsClient.CONNECT_TIMEOUT_MS,
    private val readTimeoutMs: Int = HttpsOpenFoodFactsClient.READ_TIMEOUT_MS
) : OpenFoodFactsHttpTransport {

    override fun get(url: String, headers: Map<String, String>): OpenFoodFactsHttpResponse {
        val parsedUrl = URL(url)
        if (!parsedUrl.protocol.equals("https", ignoreCase = true)) {
            throw SecurityException("Non-HTTPS URL is forbidden: ${parsedUrl.protocol}")
        }
        val connection = (parsedUrl.openConnection() as? HttpsURLConnection)
            ?: throw SecurityException("HTTPS connection required")
        return try {
            connection.instanceFollowRedirects = false
            connection.requestMethod = "GET"
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.useCaches = false
            headers.forEach { (key, value) ->
                connection.setRequestProperty(key, value)
            }

            val code = connection.responseCode
            val location = connection.getHeaderField("Location")
            val stream = if (code >= 400) connection.errorStream else connection.inputStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            OpenFoodFactsHttpResponse(
                statusCode = code,
                body = body,
                locationHeader = location
            )
        } finally {
            connection.disconnect()
        }
    }
}

object OpenFoodFactsJsonParser {

    fun parseResponse(jsonString: String, requestedBarcode: String): OpenFoodFactsResult {
        if (jsonString.isBlank()) {
            return OpenFoodFactsResult.Error(OnlineLookupError.INVALID_RESPONSE)
        }
        val root = try {
            JSONObject(jsonString)
        } catch (_: JSONException) {
            return OpenFoodFactsResult.Error(OnlineLookupError.INVALID_RESPONSE)
        }

        val hasStatus = root.has("status") && !root.isNull("status")
        val status = if (hasStatus) {
            val rawStatus = root.opt("status")
            when (rawStatus) {
                is Number -> rawStatus.toInt()
                is String -> rawStatus.trim().toIntOrNull()
                else -> null
            }
        } else {
            null
        } ?: return OpenFoodFactsResult.Error(OnlineLookupError.INVALID_RESPONSE)

        if (status == 0) {
            return OpenFoodFactsResult.NotFound(requestedBarcode)
        }
        if (status != 1) {
            return OpenFoodFactsResult.Error(OnlineLookupError.INVALID_RESPONSE)
        }

        val productObj = root.optJSONObject("product")
            ?: return OpenFoodFactsResult.Error(OnlineLookupError.INVALID_RESPONSE)

        val code = optTrimmedString(productObj, "code") ?: requestedBarcode
        val productNameEn = optTrimmedString(productObj, "product_name_en")
        val productName = optTrimmedString(productObj, "product_name")
        val brands = optTrimmedString(productObj, "brands")
        val quantity = optTrimmedString(productObj, "quantity")
        val servingSize = optTrimmedString(productObj, "serving_size")
        val servingQuantityG = optFiniteDouble(productObj, "serving_quantity")

        val nutrimentsObj = productObj.optJSONObject("nutriments")
        val nutriments = if (nutrimentsObj != null) {
            parseNutriments(nutrimentsObj)
        } else {
            OpenFoodFactsNutriments()
        }

        val product = OpenFoodFactsProduct(
            code = code,
            productNameEn = productNameEn,
            productName = productName,
            brands = brands,
            quantity = quantity,
            servingSize = servingSize,
            servingQuantityG = servingQuantityG,
            nutriments = nutriments
        )
        return OpenFoodFactsResult.Found(product = product, queriedBarcode = requestedBarcode)
    }

    private fun parseNutriments(obj: JSONObject): OpenFoodFactsNutriments {
        return OpenFoodFactsNutriments(
            energyKcal100g = optFiniteDouble(obj, "energy-kcal_100g"),
            energyKj100g = optFiniteDouble(obj, "energy-kj_100g"),
            energy100g = optFiniteDouble(obj, "energy_100g"),
            energyUnit = optTrimmedString(obj, "energy_unit"),
            proteins100g = optFiniteDouble(obj, "proteins_100g"),
            carbohydrates100g = optFiniteDouble(obj, "carbohydrates_100g"),
            fat100g = optFiniteDouble(obj, "fat_100g"),
            saturatedFat100g = optFiniteDouble(obj, "saturated-fat_100g"),
            monounsaturatedFat100g = optFiniteDouble(obj, "monounsaturated-fat_100g"),
            polyunsaturatedFat100g = optFiniteDouble(obj, "polyunsaturated-fat_100g"),
            transFat100g = optFiniteDouble(obj, "trans-fat_100g"),
            cholesterol100g = optFiniteDouble(obj, "cholesterol_100g"),
            fiber100g = optFiniteDouble(obj, "fiber_100g"),
            sugars100g = optFiniteDouble(obj, "sugars_100g"),
            addedSugars100g = optFiniteDouble(obj, "added-sugars_100g"),
            starch100g = optFiniteDouble(obj, "starch_100g"),
            alcohol100g = optFiniteDouble(obj, "alcohol_100g"),
            caffeine100g = optFiniteDouble(obj, "caffeine_100g"),
            sodium100g = optFiniteDouble(obj, "sodium_100g"),
            salt100g = optFiniteDouble(obj, "salt_100g"),
            calcium100g = optFiniteDouble(obj, "calcium_100g"),
            iron100g = optFiniteDouble(obj, "iron_100g"),
            potassium100g = optFiniteDouble(obj, "potassium_100g"),
            magnesium100g = optFiniteDouble(obj, "magnesium_100g"),
            phosphorus100g = optFiniteDouble(obj, "phosphorus_100g"),
            zinc100g = optFiniteDouble(obj, "zinc_100g"),
            copper100g = optFiniteDouble(obj, "copper_100g"),
            manganese100g = optFiniteDouble(obj, "manganese_100g"),
            selenium100g = optFiniteDouble(obj, "selenium_100g"),
            vitaminA100g = optFiniteDouble(obj, "vitamin-a_100g"),
            vitaminC100g = optFiniteDouble(obj, "vitamin-c_100g"),
            vitaminD100g = optFiniteDouble(obj, "vitamin-d_100g"),
            vitaminE100g = optFiniteDouble(obj, "vitamin-e_100g"),
            vitaminK100g = optFiniteDouble(obj, "vitamin-k_100g"),
            vitaminB1100g = optFiniteDouble(obj, "vitamin-b1_100g"),
            vitaminB2100g = optFiniteDouble(obj, "vitamin-b2_100g"),
            vitaminPp100g = optFiniteDouble(obj, "vitamin-pp_100g"),
            pantothenicAcid100g = optFiniteDouble(obj, "pantothenic-acid_100g"),
            vitaminB6100g = optFiniteDouble(obj, "vitamin-b6_100g"),
            biotin100g = optFiniteDouble(obj, "biotin_100g"),
            vitaminB9100g = optFiniteDouble(obj, "vitamin-b9_100g"),
            vitaminB12100g = optFiniteDouble(obj, "vitamin-b12_100g")
        )
    }

    private fun optTrimmedString(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val raw = obj.opt(key) ?: return null
        if (raw is Boolean || raw is JSONObject || raw is org.json.JSONArray) return null
        val text = raw.toString().trim()
        return text.ifEmpty { null }
    }

    private fun optFiniteDouble(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val raw = obj.opt(key) ?: return null
        val value = when (raw) {
            is Number -> raw.toDouble()
            is String -> raw.trim().toDoubleOrNull() ?: return null
            else -> return null
        }
        return value.takeIf { it.isFinite() }
    }
}

class HttpsOpenFoodFactsClient(
    private val transport: OpenFoodFactsHttpTransport = HttpsUrlConnectionTransport(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : OpenFoodFactsClient {

    override suspend fun fetchProduct(barcode: String): OpenFoodFactsResult {
        val trimmed = barcode.trim()
        if (trimmed.isEmpty() || !trimmed.all { it in '0'..'9' }) {
            return OpenFoodFactsResult.NotFound(barcode)
        }

        return withContext(ioDispatcher) {
            val primaryResult = fetchSingleBarcode(trimmed)
            if (primaryResult is OpenFoodFactsResult.NotFound &&
                trimmed.length == 13 &&
                trimmed.startsWith('0')
            ) {
                val upcA = trimmed.substring(1)
                fetchSingleBarcode(upcA)
            } else {
                primaryResult
            }
        }
    }

    private fun fetchSingleBarcode(digitsBarcode: String): OpenFoodFactsResult {
        var currentUrl = buildProductUrl(digitsBarcode)
        var redirectsFollowed = 0

        val headers = mapOf(
            "User-Agent" to USER_AGENT,
            "Accept" to "application/json"
        )

        while (true) {
            val response = try {
                transport.get(currentUrl, headers)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: SocketTimeoutException) {
                return OpenFoodFactsResult.Error(OnlineLookupError.TIMEOUT)
            } catch (_: SecurityException) {
                return OpenFoodFactsResult.Error(OnlineLookupError.SERVER_ERROR)
            } catch (_: IOException) {
                return OpenFoodFactsResult.Error(OnlineLookupError.NO_CONNECTION)
            }

            when (response.statusCode) {
                HttpURLConnection.HTTP_MOVED_PERM,
                HttpURLConnection.HTTP_MOVED_TEMP,
                HttpURLConnection.HTTP_SEE_OTHER,
                HTTP_TEMPORARY_REDIRECT,
                HTTP_PERMANENT_REDIRECT -> {
                    if (redirectsFollowed >= MAX_REDIRECTS) {
                        return OpenFoodFactsResult.Error(OnlineLookupError.SERVER_ERROR)
                    }
                    val nextUrl = resolveSafeRedirectUrl(currentUrl, response.locationHeader)
                        ?: return OpenFoodFactsResult.Error(OnlineLookupError.SERVER_ERROR)
                    currentUrl = nextUrl
                    redirectsFollowed++
                }
                in 200..299 -> {
                    return OpenFoodFactsJsonParser.parseResponse(response.body, digitsBarcode)
                }
                404 -> {
                    return OpenFoodFactsResult.NotFound(digitsBarcode)
                }
                429, HttpURLConnection.HTTP_UNAVAILABLE -> {
                    return OpenFoodFactsResult.Error(OnlineLookupError.RATE_LIMITED)
                }
                else -> {
                    return OpenFoodFactsResult.Error(OnlineLookupError.SERVER_ERROR)
                }
            }
        }
    }

    companion object {
        const val API_HOST = "world.openfoodfacts.org"
        const val BASE_URL = "https://$API_HOST"
        const val USER_AGENT = "WorkoutFitnessApp/1.0 (personal-use)"
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 10_000
        const val MAX_REDIRECTS = 2
        const val FIELDS_PARAM =
            "code,product_name_en,product_name,brands,quantity,serving_size,serving_quantity,nutriments"

        private const val HTTP_TEMPORARY_REDIRECT = 307
        private const val HTTP_PERMANENT_REDIRECT = 308

        fun buildProductUrl(digitsOnlyBarcode: String): String {
            return "$BASE_URL/api/v2/product/$digitsOnlyBarcode?fields=$FIELDS_PARAM"
        }

        fun resolveSafeRedirectUrl(currentUrl: String, locationHeader: String?): String? {
            val location = locationHeader?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val resolved = try {
                URI(currentUrl).resolve(location)
            } catch (_: Exception) {
                return null
            }
            val scheme = resolved.scheme ?: return null
            val host = resolved.host ?: return null
            if (!scheme.equals("https", ignoreCase = true)) return null
            if (!host.equals(API_HOST, ignoreCase = true)) return null
            return resolved.toASCIIString()
        }
    }
}
