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
 * - Extended carbs = FPU x [MealRuleSettings.extendedCarbsPerFpu], capped at [MealRuleSettings.extendedCarbsCap].
 *   Under [MIN_EXTENDED_CARBS] g they are left out, since such a small amount is not worth a second entry.
 * - Spread: 1 h under 3 FPU, 2 h from 3 to 4.5 FPU, 3 h above 4.5 FPU; one hour more for "one step longer".
 */
object MealRules {

    const val MIN_EXTENDED_CARBS = 5

    fun fpu(fatGrams: Double, proteinGrams: Double): Double =
        (fatGrams.coerceAtLeast(0.0) * 9.0 + proteinGrams.coerceAtLeast(0.0) * 4.0) / 100.0

    fun spreadHours(fpu: Double, oneStepLonger: Boolean): Int {
        val base = when {
            fpu < 3.0  -> 1
            fpu <= 4.5 -> 2
            else       -> 3
        }
        return if (oneStepLonger) base + 1 else base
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
            if (capped >= MIN_EXTENDED_CARBS) {
                extended = capped
                hours = spreadHours(fpu, settings.spreadOneStepLonger)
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
