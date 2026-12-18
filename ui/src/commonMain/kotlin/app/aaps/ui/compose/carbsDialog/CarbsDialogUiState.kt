package app.aaps.ui.compose.carbsDialog

import androidx.compose.runtime.Immutable
import app.aaps.core.interfaces.meal.FoodChoice
import app.aaps.core.interfaces.meal.MealEstimate
import app.aaps.core.interfaces.meal.MealLine
import app.aaps.core.data.model.GlucoseUnit

@Immutable
data class CarbsDialogUiState(
    // User input
    val carbs: Int = 0,
    val timeOffsetMinutes: Int = 0,
    val durationHours: Int = 0,
    val hypoTtChecked: Boolean = false,
    val eatingSoonTtChecked: Boolean = false,
    val activityTtChecked: Boolean = false,
    /**
     * False on a client whose role may enter carbs but not set a temp target. The switches are not offered and the
     * hypo target is not ticked by itself, or the master would refuse the carbs together with the target.
     */
    val canSetTempTarget: Boolean = true,
    val alarmChecked: Boolean = false,
    /** The user has set the alarm switch, so the time no longer changes it. */
    val alarmSetByUser: Boolean = false,
    val bolusReminderChecked: Boolean = false,
    val notes: String = "",
    val eventTime: Long = 0L,
    val eventTimeOriginal: Long = 0L,

    // Config (set once during init)
    val maxCarbs: Int = 0,
    // Current COB snapshot (floored, ≥0): the magnitude limit for a negative entry (COB removal). 0 ⇒ negative unavailable.
    val cobLimit: Int = 0,
    val carbsButtonIncrement1: Int = 5,
    val carbsButtonIncrement2: Int = 10,
    val carbsButtonIncrement3: Int = 20,
    val units: GlucoseUnit = GlucoseUnit.MGDL,
    val showNotesFromPreferences: Boolean = false,
    val showBolusReminder: Boolean = false,
    val hypoTtTarget: Double = 0.0,
    val hypoTtDuration: Int = 0,
    val eatingSoonTtTarget: Double = 0.0,
    val eatingSoonTtDuration: Int = 0,
    val activityTtTarget: Double = 0.0,
    val activityTtDuration: Int = 0,
    val maxCarbsDurationHours: Long = 10,
    val simpleMode: Boolean = true,

    // Meal estimator (personal build). Only filled while the Meal estimator plugin is enabled; with it off
    // these keep their defaults and the dialog behaves exactly as stock AAPS.
    val estimatorAvailable: Boolean = false,
    val estimatorFoodCount: Int = 0,
    /** How many foods of the list the last AI answer was checked against; -1 when not known. */
    val estimatorAiListSize: Int = -1,
    val estimatorQuery: String = "",
    val estimatorResults: List<FoodChoice> = emptyList(),
    val estimatorLines: List<MealLine> = emptyList(),
    val estimate: MealEstimate? = null,
    /** Extended carbs waiting for their own second confirmation after OK (0 = none). */
    val pendingExtendedCarbs: Int = 0,
    val pendingExtendedHours: Int = 0,
    /** When "Use these numbers" was pressed, to drop an estimate that has gone stale. */
    val estimateAppliedAt: Long = 0L,
    /** Optional AI lookup: true only when the user turned it on and typed an OpenRouter key. */
    val estimatorAiReady: Boolean = false,
    val estimatorAiBusy: Boolean = false,
    /** Foods the AI suggested, to add like any other food. Marked with [app.aaps.core.interfaces.meal.AI_FOOD_CATEGORY], or [app.aaps.core.interfaces.meal.AI_LIST_MATCH_CATEGORY] when matched to the user's own list, or [app.aaps.core.interfaces.meal.AI_LIST_MAYBE_CATEGORY] for a possible match offered beside the AI's guess. */
    val estimatorAiResults: List<FoodChoice> = emptyList(),
    val estimatorAiNote: String? = null,
    val estimatorAiError: String? = null
)

val CarbsDialogUiState.eventTimeChanged: Boolean
    get() = eventTime != eventTimeOriginal

val CarbsDialogUiState.alarmEnabled: Boolean
    get() = carbs > 0 && timeOffsetMinutes > 0
