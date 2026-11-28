package com.example.scanner.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenFoodFactsClientTest {

    private fun readFixture(name: String): String {
        val stream = checkNotNull(javaClass.classLoader?.getResourceAsStream("off/$name")) {
            "Missing test fixture off/$name"
        }
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    @Test
    fun `parses full product JSON fixture and sends expected HTTPS URL, fields, and User-Agent`() = runBlocking {
        val fullJson = readFixture("full_product.json")
        var capturedUrl = ""
        var capturedHeaders: Map<String, String> = emptyMap()

        val client = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { url, headers ->
                capturedUrl = url
                capturedHeaders = headers
                OpenFoodFactsHttpResponse(statusCode = 200, body = fullJson)
            }
        )

        val result = client.fetchProduct("4006381333931")
        assertTrue(result is OpenFoodFactsResult.Found)
        val found = result as OpenFoodFactsResult.Found
        assertEquals("4006381333931", found.queriedBarcode)
        assertEquals("Oat Crisps", found.product.productNameEn)
        assertEquals("Nordic Grain", found.product.brands)
        assertEquals(30.0, found.product.servingQuantityG!!, 0.001)
        assertEquals(410.0, found.product.nutriments.energyKcal100g!!, 0.001)
        assertEquals(0.12, found.product.nutriments.calcium100g!!, 0.0001)

        assertEquals(
            "https://world.openfoodfacts.org/api/v2/product/4006381333931?fields=code,product_name_en,product_name,brands,quantity,serving_size,serving_quantity,nutriments",
            capturedUrl
        )
        assertEquals("WorkoutFitnessApp/1.0 (personal-use)", capturedHeaders["User-Agent"])
        assertEquals("application/json", capturedHeaders["Accept"])
    }

    @Test
    fun `status 0 fixture and HTTP 404 map to NotFound`() = runBlocking {
        val statusZeroJson = readFixture("not_found_status_0.json")
        val statusZeroClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                OpenFoodFactsHttpResponse(statusCode = 200, body = statusZeroJson)
            }
        )
        assertEquals(
            OpenFoodFactsResult.NotFound("4000000000001"),
            statusZeroClient.fetchProduct("4000000000001")
        )

        val http404Client = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                OpenFoodFactsHttpResponse(statusCode = 404, body = statusZeroJson)
            }
        )
        assertEquals(
            OpenFoodFactsResult.NotFound("4000000000001"),
            http404Client.fetchProduct("4000000000001")
        )
    }

    @Test
    fun `malformed JSON, blank body, HTTP 429, HTTP 503, timeouts, and IO exceptions map cleanly`() = runBlocking {
        val malformedClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                OpenFoodFactsHttpResponse(statusCode = 200, body = readFixture("malformed.json"))
            }
        )
        assertEquals(
            OpenFoodFactsResult.Error(OnlineLookupError.INVALID_RESPONSE),
            malformedClient.fetchProduct("4006381333931")
        )

        val blankClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                OpenFoodFactsHttpResponse(statusCode = 200, body = "   ")
            }
        )
        assertEquals(
            OpenFoodFactsResult.Error(OnlineLookupError.INVALID_RESPONSE),
            blankClient.fetchProduct("4006381333931")
        )

        val rateLimitClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                OpenFoodFactsHttpResponse(statusCode = 429, body = "")
            }
        )
        assertEquals(
            OpenFoodFactsResult.Error(OnlineLookupError.RATE_LIMITED),
            rateLimitClient.fetchProduct("4006381333931")
        )

        val unavailable503Client = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                OpenFoodFactsHttpResponse(statusCode = 503, body = "")
            }
        )
        assertEquals(
            OpenFoodFactsResult.Error(OnlineLookupError.RATE_LIMITED),
            unavailable503Client.fetchProduct("4006381333931")
        )

        val serverError500Client = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                OpenFoodFactsHttpResponse(statusCode = 500, body = "")
            }
        )
        assertEquals(
            OpenFoodFactsResult.Error(OnlineLookupError.SERVER_ERROR),
            serverError500Client.fetchProduct("4006381333931")
        )

        val timeoutClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                throw SocketTimeoutException("read timed out")
            }
        )
        assertEquals(
            OpenFoodFactsResult.Error(OnlineLookupError.TIMEOUT),
            timeoutClient.fetchProduct("4006381333931")
        )

        val offlineClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                throw UnknownHostException("world.openfoodfacts.org")
            }
        )
        assertEquals(
            OpenFoodFactsResult.Error(OnlineLookupError.NO_CONNECTION),
            offlineClient.fetchProduct("4006381333931")
        )

        val ioErrorClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                throw IOException("network reset")
            }
        )
        assertEquals(
            OpenFoodFactsResult.Error(OnlineLookupError.NO_CONNECTION),
            ioErrorClient.fetchProduct("4006381333931")
        )
    }

    @Test
    fun `non-digit barcode returns NotFound without touching network`() = runBlocking {
        var calls = 0
        val client = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                calls++
                OpenFoodFactsHttpResponse(statusCode = 200, body = readFixture("full_product.json"))
            }
        )

        assertEquals(OpenFoodFactsResult.NotFound("QR:MY-APP-123"), client.fetchProduct("QR:MY-APP-123"))
        assertEquals(OpenFoodFactsResult.NotFound(""), client.fetchProduct(""))
        assertEquals(OpenFoodFactsResult.NotFound("400-6381"), client.fetchProduct("400-6381"))
        assertEquals(0, calls)
    }

    @Test
    fun `leading-zero 13-digit barcode retries once as 12-digit UPC-A when NotFound`() = runBlocking {
        val fullJson = readFixture("full_product.json")
        val requestedUrls = mutableListOf<String>()
        val client = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { url, _ ->
                requestedUrls.add(url)
                if (url.contains("/product/0036000291452?")) {
                    OpenFoodFactsHttpResponse(statusCode = 404, body = readFixture("not_found_status_0.json"))
                } else {
                    OpenFoodFactsHttpResponse(statusCode = 200, body = fullJson)
                }
            }
        )

        val result = client.fetchProduct("0036000291452")
        assertTrue(result is OpenFoodFactsResult.Found)
        assertEquals("036000291452", (result as OpenFoodFactsResult.Found).queriedBarcode)
        assertEquals(2, requestedUrls.size)
        assertTrue(requestedUrls[0].contains("/product/0036000291452?"))
        assertTrue(requestedUrls[1].contains("/product/036000291452?"))

        // Non-zero-prefixed 13-digit EAN-13 must NOT retry
        val eanCalls = mutableListOf<String>()
        val noRetryClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { url, _ ->
                eanCalls.add(url)
                OpenFoodFactsHttpResponse(statusCode = 404, body = readFixture("not_found_status_0.json"))
            }
        )
        assertEquals(OpenFoodFactsResult.NotFound("4006381333931"), noRetryClient.fetchProduct("4006381333931"))
        assertEquals(1, eanCalls.size)
    }

    @Test
    fun `redirects follow at most 2 same-host HTTPS redirects and reject anything else as ServerError`() = runBlocking {
        val fullJson = readFixture("full_product.json")

        // 1. Two same-host HTTPS redirects -> allowed and succeeds
        val twoHopUrls = mutableListOf<String>()
        val twoHopClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { url, _ ->
                twoHopUrls.add(url)
                when (twoHopUrls.size) {
                    1 -> OpenFoodFactsHttpResponse(
                        statusCode = 301,
                        body = "",
                        locationHeader = "https://world.openfoodfacts.org/api/v2/product/redirect-1"
                    )
                    2 -> OpenFoodFactsHttpResponse(
                        statusCode = 302,
                        body = "",
                        locationHeader = "/api/v2/product/redirect-2"
                    )
                    else -> OpenFoodFactsHttpResponse(statusCode = 200, body = fullJson)
                }
            }
        )
        val twoHopResult = twoHopClient.fetchProduct("4006381333931")
        assertTrue(twoHopResult is OpenFoodFactsResult.Found)
        assertEquals(3, twoHopUrls.size)
        assertEquals("https://world.openfoodfacts.org/api/v2/product/redirect-1", twoHopUrls[1])
        assertEquals("https://world.openfoodfacts.org/api/v2/product/redirect-2", twoHopUrls[2])

        // 2. Three same-host HTTPS redirects -> stops after 2 redirects and returns ServerError
        var threeHopCount = 0
        val threeHopClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                threeHopCount++
                OpenFoodFactsHttpResponse(
                    statusCode = 302,
                    body = "",
                    locationHeader = "https://world.openfoodfacts.org/api/v2/product/hop-$threeHopCount"
                )
            }
        )
        assertEquals(
            OpenFoodFactsResult.Error(OnlineLookupError.SERVER_ERROR),
            threeHopClient.fetchProduct("4006381333931")
        )
        assertEquals(3, threeHopCount) // initial + 2 redirects; 3rd redirect rejected without 4th fetch

        // 3. Downgrade redirect to HTTP on same host -> rejected immediately with ServerError
        var httpRedirectCount = 0
        val httpDowngradeClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                httpRedirectCount++
                OpenFoodFactsHttpResponse(
                    statusCode = 301,
                    body = "",
                    locationHeader = "http://world.openfoodfacts.org/api/v2/product/4006381333931"
                )
            }
        )
        assertEquals(
            OpenFoodFactsResult.Error(OnlineLookupError.SERVER_ERROR),
            httpDowngradeClient.fetchProduct("4006381333931")
        )
        assertEquals(1, httpRedirectCount)

        // 4. Cross-host HTTPS redirect -> rejected immediately with ServerError
        var crossHostCount = 0
        val crossHostClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                crossHostCount++
                OpenFoodFactsHttpResponse(
                    statusCode = 302,
                    body = "",
                    locationHeader = "https://evil.example.org/api/v2/product/4006381333931"
                )
            }
        )
        assertEquals(
            OpenFoodFactsResult.Error(OnlineLookupError.SERVER_ERROR),
            crossHostClient.fetchProduct("4006381333931")
        )
        assertEquals(1, crossHostCount)

        // 5. Redirect with missing Location header -> ServerError
        val missingLocationClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                OpenFoodFactsHttpResponse(statusCode = 302, body = "", locationHeader = null)
            }
        )
        assertEquals(
            OpenFoodFactsResult.Error(OnlineLookupError.SERVER_ERROR),
            missingLocationClient.fetchProduct("4006381333931")
        )
    }

    @Test
    fun `rethrows CancellationException instead of swallowing coroutine cancellation`() = runBlocking {
        val cancellingClient = HttpsOpenFoodFactsClient(
            transport = OpenFoodFactsHttpTransport { _, _ ->
                throw CancellationException("caller cancelled")
            }
        )
        try {
            cancellingClient.fetchProduct("4006381333931")
            fail("Expected CancellationException to be rethrown")
        } catch (expected: CancellationException) {
            assertEquals("caller cancelled", expected.message)
        }
    }
}
