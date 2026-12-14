package app.aaps.plugins.mealestimator.estimator

import app.aaps.core.interfaces.meal.MealEstimate
import app.aaps.core.interfaces.meal.MealLine
import kotlin.math.roundToInt

/** The settings the rules use. Defaults are the ones the owner of this build chose from his own dosing records. */
data class MealRuleSettings(
    val suggestExtendedCarbs: Boolean = true,
    val extendedCarbsPerFpu: Int = 10,
    val extendedCarbsCap: Int = 50,
    val spreadOneStepLonger: Boolean = false,
    val secondLookGrams: Int = 100
)

/**
 * Pure rules, no Android, no network, no AI. These are what run when the phone is offline.
 *
 * - Carbs now = the food table's carbs for the picked portions.
 * - FPU = (fat x 9 + protein x 4) / 100.
 * - Extended carbs = FPU x [MealRuleSettings.extendedCarbsPerFpu] (10 by default, i.e. (fat x 9 + protein x 4) / 10),
 *   capped at [MealRuleSettings.extendedCarbsCap].
 * - Spread hours = FPU - 2, rounded to whole hours (AAPS takes whole hours), at most [MAX_HOURS]; one hour more
 *   for "one step longer". This is the owner's own formula: hours = max((fat x 9 + protein x 4) / 100 - 2, 0).
 * - At 2 FPU or less the formula gives 0 hours, so no extended carbs are suggested.
 */
object MealRules {

    /** AAPS's own limit for a carbs duration (HardLimits.MAX_CARBS_DURATION_HOURS). */
    const val MAX_HOURS = 10

    fun fpu(fatGrams: Double, proteinGrams: Double): Double =
        (fatGrams.coerceAtLeast(0.0) * 9.0 + proteinGrams.coerceAtLeast(0.0) * 4.0) / 100.0

    /** Whole hours to spread the extended carbs over; 0 means the meal gets no extended carbs. */
    fun spreadHours(fpu: Double, oneStepLonger: Boolean): Int {
        val base = (fpu - 2.0).coerceAtLeast(0.0).roundToInt()
        if (base == 0) return 0
        return (if (oneStepLonger) base + 1 else base).coerceAtMost(MAX_HOURS)
    }

    fun estimate(lines: List<MealLine>, settings: MealRuleSettings = MealRuleSettings()): MealEstimate {
        val used = lines.filter { it.servings > 0.0 }
        val carbs = used.sumOf { it.food.carbs * it.servings }
        val fat = used.sumOf { it.food.fat * it.servings }
        val protein = used.sumOf { it.food.protein * it.servings }
        val fpu = fpu(fat, protein)
        val carbsNow = carbs.roundToInt().coerceAtLeast(0)

        val notes = mutableListOf<String>()
        var extended = 0
        var hours = 0
        if (settings.suggestExtendedCarbs) {
            val raw = (fpu * settings.extendedCarbsPerFpu).roundToInt()
            val capped = raw.coerceAtMost(settings.extendedCarbsCap).coerceAtLeast(0)
            val spread = spreadHours(fpu, settings.spreadOneStepLonger)
            if (capped > 0 && spread > 0) {
                extended = capped
                hours = spread
                if (raw > settings.extendedCarbsCap)
                    notes += "Extended carbs capped at ${settings.extendedCarbsCap} g (the rule gave $raw g)."
            }
        }
        val missingMacros = used.filter { it.food.fat == 0.0 && it.food.protein == 0.0 && it.food.carbs > 0.0 }
        if (settings.suggestExtendedCarbs && missingMacros.isNotEmpty())
            notes += "No fat or protein saved for: ${missingMacros.joinToString { it.food.name }}."
        val total = carbsNow + extended
        val secondLook = total > settings.secondLookGrams
        if (secondLook) notes += "Large meal ($total g in all). Check the portions before you press OK."

        return MealEstimate(
            carbsNow = carbsNow,
            fpu = (fpu * 10.0).roundToInt() / 10.0,
            extendedCarbs = extended,
            extendedHours = hours,
            needsSecondLook = secondLook,
            notes = notes
        )
    }
}
