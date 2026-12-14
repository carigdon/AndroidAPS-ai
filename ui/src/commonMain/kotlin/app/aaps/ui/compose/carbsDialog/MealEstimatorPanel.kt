package app.aaps.ui.compose.carbsDialog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
    modifier: Modifier = Modifier
) {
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
                return@Column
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

            uiState.estimatorLines.forEachIndexed { index, line ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(line.food.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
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

private fun formatServings(servings: Double): String =
    if (servings % 1.0 == 0.0) servings.toInt().toString() else servings.toString()
