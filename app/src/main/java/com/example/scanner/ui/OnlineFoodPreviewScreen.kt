package com.example.scanner.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.customfoods.domain.DuplicateBarcodeError
import com.example.foods.domain.SaltEquivalent
import com.example.foods.domain.ServingCalculator
import com.example.scanner.data.MappedOpenFoodFactsProduct
import com.example.scanner.data.OffNutritionBasisLabel
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OnlineFoodPreviewScreen(
    product: MappedOpenFoodFactsProduct,
    isSaving: Boolean,
    duplicateBarcodeError: DuplicateBarcodeError?,
    saveError: OnlineProductSaveError? = null,
    onSaveAndLog: () -> Unit,
    onOpenExistingDuplicate: () -> Unit,
    onDismissSaveError: () -> Unit = {},
    onScanAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler {
        onScanAgain()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val saveFailedMsg = stringResource(R.string.off_preview_save_failed_message)
    val retryLabel = stringResource(R.string.action_retry)

    LaunchedEffect(saveError) {
        if (saveError == null) {
            snackbarHostState.currentSnackbarData?.dismiss()
        } else {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = when (saveError) {
                OnlineProductSaveError.SaveFailed -> snackbarHostState.showSnackbar(
                    message = saveFailedMsg,
                    actionLabel = retryLabel,
                    duration = SnackbarDuration.Short
                )
            }
            onDismissSaveError()
            if (result == SnackbarResult.ActionPerformed) {
                onSaveAndLog()
            }
        }
    }

    val basisBadgeText = stringResource(
        if (product.nutritionBasisLabel == OffNutritionBasisLabel.PER_100ML) {
            R.string.off_preview_basis_badge_100ml
        } else {
            R.string.off_preview_basis_badge_100g
        }
    )
    val basisSectionSubtitle = stringResource(
        if (product.nutritionBasisLabel == OffNutritionBasisLabel.PER_100ML) {
            R.string.off_preview_basis_per_100ml
        } else {
            R.string.off_preview_basis_per_100g
        }
    )

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("off_preview_screen"),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.testTag("off_preview_snackbar_host")
            )
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.title_off_preview),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onScanAgain,
                        modifier = Modifier
                            .size(MinTouchTarget)
                            .testTag("off_preview_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = ScreenMaxWidth)
                            .padding(horizontal = Spacing16, vertical = Spacing12)
                    ) {
                        val stackButtons = maxWidth < 340.dp || (LocalDensity.current.fontScale >= 1.3f && maxWidth < 448.dp)
                        if (stackButtons) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(Spacing8)
                            ) {
                                Button(
                                    onClick = onSaveAndLog,
                                    enabled = !isSaving,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = MinTouchTarget)
                                        .testTag("off_preview_save_button")
                                ) {
                                    PreviewSaveButtonContent(isSaving = isSaving)
                                }
                                OutlinedButton(
                                    onClick = onScanAgain,
                                    enabled = !isSaving,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = MinTouchTarget)
                                        .testTag("off_preview_discard_button")
                                ) {
                                    Text(stringResource(R.string.action_scan_again))
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(Spacing12),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = onScanAgain,
                                    enabled = !isSaving,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = MinTouchTarget)
                                        .testTag("off_preview_discard_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.action_scan_again),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = onSaveAndLog,
                                    enabled = !isSaving,
                                    modifier = Modifier
                                        .weight(1.4f)
                                        .heightIn(min = MinTouchTarget)
                                        .testTag("off_preview_save_button")
                                ) {
                                    PreviewSaveButtonContent(isSaving = isSaving)
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing16, vertical = Spacing12),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = ScreenMaxWidth),
                verticalArrangement = Arrangement.spacedBy(Spacing12)
            ) {
                if (product.showIncompleteBanner) {
                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("off_preview_incomplete_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing4)
                        ) {
                            Text(
                                text = stringResource(R.string.off_preview_incomplete_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            if (product.hasInconsistentMacros || product.hasImplausibleEnergy) {
                                Text(
                                    text = stringResource(R.string.off_preview_incomplete_inconsistent_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.off_preview_incomplete_missing_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }

                if (duplicateBarcodeError != null) {
                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("off_preview_duplicate_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing8)
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.error_duplicate_barcode,
                                    duplicateBarcodeError.existingFoodName
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            OutlinedButton(
                                onClick = onOpenExistingDuplicate,
                                modifier = Modifier
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("off_preview_open_existing_button")
                            ) {
                                Text(stringResource(R.string.action_open_existing_food))
                            }
                        }
                    }
                }

                // Header Card
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("off_preview_header_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing16),
                        verticalArrangement = Arrangement.spacedBy(Spacing8)
                    ) {
                        Text(
                            text = product.name,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("off_preview_name")
                        )

                        val metaSummary = listOfNotNull(product.brand, product.quantity).joinToString(" · ")
                        if (metaSummary.isNotEmpty()) {
                            Text(
                                text = metaSummary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("off_preview_meta")
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing8),
                            verticalArrangement = Arrangement.spacedBy(Spacing4)
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(Spacing8)
                                    )
                                    .padding(horizontal = Spacing12, vertical = Spacing4)
                                    .testTag("off_preview_basis_badge")
                            ) {
                                Text(
                                    text = basisBadgeText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .background(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(Spacing8)
                                    )
                                    .padding(horizontal = Spacing12, vertical = Spacing4)
                                    .testTag("off_preview_barcode_badge")
                            ) {
                                Text(
                                    text = product.barcode,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (product.nutritionBasisLabel == OffNutritionBasisLabel.PER_100ML) {
                            Text(
                                text = stringResource(R.string.off_preview_liquid_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Energy & Macronutrients Card
                Card(
                    shape = CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("off_preview_macros_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing16),
                        verticalArrangement = Arrangement.spacedBy(Spacing8)
                    ) {
                        Text(
                            text = stringResource(R.string.off_preview_section_macros),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = basisSectionSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("off_preview_basis_subtitle")
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        val energyText = product.nutrientsPer100g["energy_kcal"]?.let {
                            stringResource(
                                R.string.off_preview_value_kcal,
                                ServingCalculator.formatForDisplay("energy_kcal", it)
                            )
                        } ?: stringResource(R.string.off_preview_value_missing)
                        val proteinText = product.nutrientsPer100g["protein_g"]?.let {
                            stringResource(
                                R.string.off_preview_value_grams,
                                ServingCalculator.formatForDisplay("protein_g", it)
                            )
                        } ?: stringResource(R.string.off_preview_value_missing)
                        val carbsText = product.nutrientsPer100g["carbs_g"]?.let {
                            stringResource(
                                R.string.off_preview_value_grams,
                                ServingCalculator.formatForDisplay("carbs_g", it)
                            )
                        } ?: stringResource(R.string.off_preview_value_missing)
                        val fatText = product.nutrientsPer100g["fat_g"]?.let {
                            stringResource(
                                R.string.off_preview_value_grams,
                                ServingCalculator.formatForDisplay("fat_g", it)
                            )
                        } ?: stringResource(R.string.off_preview_value_missing)

                        PreviewNutrientRow(
                            label = stringResource(R.string.off_preview_label_energy),
                            value = energyText,
                            testTag = "off_preview_energy_row"
                        )
                        PreviewNutrientRow(
                            label = stringResource(R.string.off_preview_label_protein),
                            value = proteinText,
                            testTag = "off_preview_protein_row"
                        )
                        PreviewNutrientRow(
                            label = stringResource(R.string.off_preview_label_carbs),
                            value = carbsText,
                            testTag = "off_preview_carbs_row"
                        )
                        PreviewNutrientRow(
                            label = stringResource(R.string.off_preview_label_fat),
                            value = fatText,
                            testTag = "off_preview_fat_row"
                        )
                    }
                }

                // Other reported nutrients (never fills missing keys with 0)
                val otherNutrients = product.nutrientsPer100g.entries.filterNot { (key, _) ->
                    key == "energy_kcal" || key == "protein_g" || key == "carbs_g" || key == "fat_g"
                }
                if (otherNutrients.isNotEmpty()) {
                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("off_preview_other_nutrients_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing8)
                        ) {
                            Text(
                                text = stringResource(R.string.off_preview_section_other_nutrients),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            otherNutrients.forEach { (key, amount) ->
                                val unit = unitSuffixForCatalogKey(key)
                                PreviewNutrientRow(
                                    label = displayLabelForCatalogKey(key),
                                    value = stringResource(
                                        R.string.format_nutrient_value,
                                        ServingCalculator.formatForDisplay(key, amount),
                                        unit
                                    ),
                                    testTag = "off_preview_nutrient_$key"
                                )
                                if (key == "sodium_mg") {
                                    val saltGrams = SaltEquivalent.saltGramsFromSodiumMg(amount)
                                    val saltNum = SaltEquivalent.formatSaltGramsValue(saltGrams)
                                    if (saltNum != null) {
                                        val saltValue = stringResource(
                                            R.string.off_preview_value_grams,
                                            saltNum
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .semantics(mergeDescendants = true) {}
                                                .testTag("off_preview_salt_equivalent_row"),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = stringResource(R.string.label_salt_equivalent),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(end = Spacing8)
                                            )
                                            Text(
                                                text = saltValue,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Portions Card
                if (product.portions.isNotEmpty()) {
                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("off_preview_portions_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing8)
                        ) {
                            Text(
                                text = stringResource(R.string.off_preview_section_portions),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            product.portions.forEach { portion ->
                                PreviewNutrientRow(
                                    label = portion.label,
                                    value = stringResource(
                                        R.string.off_preview_portion_grams,
                                        formatPortionWeight(portion.gramWeight)
                                    )
                                )
                            }
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.off_preview_attribution_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(vertical = Spacing4)
                        .testTag("off_preview_attribution")
                )

                Spacer(modifier = Modifier.height(Spacing24))
            }
        }
    }
}

@Composable
private fun PreviewSaveButtonContent(isSaving: Boolean) {
    if (isSaving) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing8)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Text(stringResource(R.string.action_saving))
        }
    } else {
        Text(
            text = stringResource(R.string.action_save_and_log),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PreviewNutrientRow(
    label: String,
    value: String,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(end = Spacing8)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatPortionWeight(grams: Double): String {
    return if (grams % 1.0 == 0.0) {
        String.format(Locale.US, "%.0f", grams)
    } else {
        String.format(Locale.US, "%.1f", grams)
    }
}

private fun unitSuffixForCatalogKey(key: String): String {
    return when {
        key.endsWith("_mg") -> "mg"
        key.endsWith("_ug") -> "µg"
        key.endsWith("_kcal") -> "kcal"
        else -> "g"
    }
}

private fun displayLabelForCatalogKey(key: String): String {
    val clean = key
        .removeSuffix("_kcal")
        .removeSuffix("_mg")
        .removeSuffix("_ug")
        .removeSuffix("_g")
    return clean.split('_').joinToString(" ") { part ->
        part.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
        }
    }
}
