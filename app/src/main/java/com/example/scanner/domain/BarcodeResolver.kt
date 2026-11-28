package com.example.scanner.domain

import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodsRepository
import com.example.scanner.data.MappedOpenFoodFactsProduct
import com.example.scanner.data.OnlineLookupError
import com.example.scanner.data.OpenFoodFactsClient
import com.example.scanner.data.OpenFoodFactsResult

sealed interface BarcodeResolution {
    data class LocalFood(
        val food: FoodEntity,
        val barcode: String
    ) : BarcodeResolution

    data class OnlineProduct(
        val product: MappedOpenFoodFactsProduct,
        val barcode: String
    ) : BarcodeResolution

    data class NotFound(
        val barcode: String,
        val checkedOnline: Boolean
    ) : BarcodeResolution

    data class OnlineError(
        val barcode: String,
        val error: OnlineLookupError
    ) : BarcodeResolution
}

/**
 * Resolves a normalized barcode into a local [FoodEntity] or an online product match.
 */
interface BarcodeResolver {
    suspend fun resolve(normalizedBarcode: String): FoodEntity?

    suspend fun resolveDetailed(normalizedBarcode: String): BarcodeResolution {
        val local = resolve(normalizedBarcode)
        return if (local != null) {
            BarcodeResolution.LocalFood(food = local, barcode = normalizedBarcode)
        } else {
            BarcodeResolution.NotFound(barcode = normalizedBarcode, checkedOnline = false)
        }
    }
}

class LocalCustomFoodBarcodeResolver(
    private val foodsRepository: FoodsRepository
) : BarcodeResolver {
    override suspend fun resolve(normalizedBarcode: String): FoodEntity? {
        return foodsRepository.findByBarcode(normalizedBarcode)
    }
}

/**
 * Resolves locally saved custom foods first, and falls back to Open Food Facts only when
 * the local database has no match AND online barcode lookup is enabled in Settings.
 */
class ChainedBarcodeResolver(
    private val localRepository: FoodsRepository,
    private val openFoodFactsClient: OpenFoodFactsClient,
    private val isOnlineLookupEnabled: () -> Boolean
) : BarcodeResolver {

    override suspend fun resolve(normalizedBarcode: String): FoodEntity? {
        return localRepository.findByBarcode(normalizedBarcode)
    }

    override suspend fun resolveDetailed(normalizedBarcode: String): BarcodeResolution {
        val local = localRepository.findByBarcode(normalizedBarcode)
        if (local != null) {
            return BarcodeResolution.LocalFood(food = local, barcode = normalizedBarcode)
        }
        if (!isOnlineLookupEnabled()) {
            return BarcodeResolution.NotFound(barcode = normalizedBarcode, checkedOnline = false)
        }
        return when (val remote = openFoodFactsClient.fetchProduct(normalizedBarcode)) {
            is OpenFoodFactsResult.Found -> {
                val mapped = OpenFoodFactsMapper.map(
                    product = remote.product,
                    normalizedBarcode = normalizedBarcode
                )
                BarcodeResolution.OnlineProduct(product = mapped, barcode = normalizedBarcode)
            }
            is OpenFoodFactsResult.NotFound -> {
                BarcodeResolution.NotFound(barcode = normalizedBarcode, checkedOnline = true)
            }
            is OpenFoodFactsResult.Error -> {
                BarcodeResolution.OnlineError(barcode = normalizedBarcode, error = remote.error)
            }
        }
    }
}
