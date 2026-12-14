package app.aaps.ui.compose.carbsDialog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.meal.AI_FOOD_CATEGORY
import app.aaps.core.interfaces.meal.AI_LIST_MATCH_CATEGORY
import app.aaps.core.interfaces.meal.AI_LIST_MAYBE_CATEGORY
import app.aaps.core.interfaces.meal.FoodChoice
import kotlin.math.roundToInt

/**
 * Meal estimator panel (personal build). Shown in the Carbs dialog only while the Meal estimator plugin is
 * enabled. It never enters anything by itself: "Use these numbers" copies the estimate into the Carbs field,
 * and the user still presses OK and confirms. English text only, on purpose: this is not an upstream feature.
 */
@Composable
internal fun MealEstimatorPanel(
    uiState: CarbsDialogUiState,
    onQueryChange: (String) -> Unit,
    onAddFood: (FoodChoice) -> Unit,
    onServingsChange: (index: Int, servings: Double) -> Unit,
    onRemoveLine: (Int) -> Unit,
    onApply: () -> Unit,
    onSkipExtended: () -> Unit,
    modifier: Modifier = Modifier,
    onAskAi: (photoJpeg: ByteArray?) -> Unit = {},
    onAddAiFood: (FoodChoice) -> Unit = {},
    onCancelAi: () -> Unit = {},
    onAiError: (String) -> Unit = {}
) {
    // Created even while the AI lookup is off, because launchers must be registered unconditionally.
    val photoPicker = rememberMealPhotoPicker(onPhoto = { onAskAi(it) }, onError = onAiError)
    var expanded by rememberSaveable { mutableStateOf(false) }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Restaurant, contentDescription = null)
                Text("Meal estimate", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = if (expanded) "Fold" else "Open")
            }

            // Shown even when folded, so extended carbs waiting for OK are never hidden.
            if (uiState.pendingExtendedCarbs > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "After OK you'll be asked about ${uiState.pendingExtendedCarbs} g extended carbs over ${uiState.pendingExtendedHours} h.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onSkipExtended) { Text("Skip") }
                }
            }

            if (!expanded) return@Column

            if (uiState.estimatorFoodCount == 0) {
                Text(
                    "Your food list in AAPS is empty. Foods come from Nightscout (NSClient V3) once the food sync has run.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!uiState.estimatorAiReady && uiState.estimatorLines.isEmpty()) return@Column
            }

            OutlinedTextField(
                value = uiState.estimatorQuery,
                onValueChange = onQueryChange,
                label = { Text("Add a food") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            uiState.estimatorResults.forEach { food ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onAddFood(food) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(food.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${food.carbs.roundToInt()} g", style = MaterialTheme.typography.bodySmall)
                }
            }

            if (uiState.estimatorAiReady) {
                AiLookupSection(uiState, photoPicker, onAskAi, onAddAiFood, onCancelAi)
            }

            uiState.estimatorLines.forEachIndexed { index, line ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val label = when (line.food.category) {
                        AI_FOOD_CATEGORY -> "${line.food.name} (AI, ${line.food.unit})"
                        AI_LIST_MATCH_CATEGORY, AI_LIST_MAYBE_CATEGORY -> "${line.food.name} (your list, ${line.food.unit})"
                        else -> line.food.name
                    }
                    Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onServingsChange(index, line.servings - 0.5) }) { Icon(Icons.Default.Remove, contentDescription = "Less") }
                    Text(formatServings(line.servings))
                    IconButton(onClick = { onServingsChange(index, line.servings + 0.5) }) { Icon(Icons.Default.Add, contentDescription = "More") }
                    IconButton(onClick = { onRemoveLine(index) }) { Icon(Icons.Default.Close, contentDescription = "Remove") }
                }
            }

            uiState.estimate?.let { estimate ->
                val summary = buildString {
                    append("Carbs now ${estimate.carbsNow} g")
                    if (estimate.extendedCarbs > 0) append(", then ${estimate.extendedCarbs} g extended over ${estimate.extendedHours} h")
                    append(" (FPU ${estimate.fpu})")
                }
                Text(summary, style = MaterialTheme.typography.bodyMedium)
                if (uiState.estimatorLines.any { it.food.category == AI_FOOD_CATEGORY }) {
                    Text(
                        "Includes an AI guess. Check it against what's on your plate before you use it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (uiState.estimatorLines.any { it.food.category == AI_LIST_MATCH_CATEGORY || it.food.category == AI_LIST_MAYBE_CATEGORY }) {
                    Text(
                        "Uses your numbers, but the AI picked the food. Check the servings against your plate.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                estimate.notes.forEach { note ->
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (estimate.needsSecondLook) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(onClick = onApply, modifier = Modifier.fillMaxWidth()) { Text("Use these numbers") }
            }
        }
    }
}

/** The optional AI lookup: ask about the typed text, or take or pick a photo. Shown only while it is set up. */
@Composable
private fun AiLookupSection(
    uiState: CarbsDialogUiState,
    photoPicker: MealPhotoPicker?,
    onAskAi: (photoJpeg: ByteArray?) -> Unit,
    onAddAiFood: (FoodChoice) -> Unit,
    onCancelAi: () -> Unit
) {
    val busy = uiState.estimatorAiBusy
    val query = uiState.estimatorQuery.trim()
    if (query.isNotEmpty() && !busy) {
        OutlinedButton(onClick = { onAskAi(null) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null)
            Text("  Ask AI about \"${query.take(30)}\"", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (photoPicker != null && !busy) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = photoPicker.takePhoto, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.PhotoCamera, contentDescription = null)
                Text("  Take photo")
            }
            OutlinedButton(onClick = photoPicker.pickPhoto, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                Text("  Pick photo")
            }
        }
        if (query.isNotEmpty()) {
            Text(
                "The text above goes with the photo, so you can add details like \"half eaten\".",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    if (busy) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Asking AI...", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onCancelAi) { Text("Stop") }
        }
    }
    uiState.estimatorAiError?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    if (uiState.estimatorAiResults.isNotEmpty()) {
        Text("AI suggests (tap the ones to add):", style = MaterialTheme.typography.labelMedium)
        uiState.estimatorAiResults.forEach { food ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onAddAiFood(food) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val source = when (food.category) {
                        AI_LIST_MATCH_CATEGORY -> "From your list"
                        AI_LIST_MAYBE_CATEGORY -> "Maybe yours"
                        else                   -> "AI guess"
                    }
                    Text("${food.name} ($source)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${food.unit} · fat ${food.fat.roundToInt()} g · protein ${food.protein.roundToInt()} g",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text("${food.carbs.roundToInt()} g", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (uiState.estimatorAiResults.isNotEmpty()) {
        when {
            uiState.estimatorAiListSize == 0 -> Text(
                "Your food list in AAPS was empty, so nothing could be matched to it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
            uiState.estimatorAiListSize > 0  -> Text(
                "Checked against the ${uiState.estimatorAiListSize} foods in your list.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    uiState.estimatorAiNote?.let {
        Text("AI note: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun formatServings(servings: Double): String =
    if (servings % 1.0 == 0.0) servings.toInt().toString() else servings.toString()
