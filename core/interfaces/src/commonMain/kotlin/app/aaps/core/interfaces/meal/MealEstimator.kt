package app.aaps.core.interfaces.meal

/**
 * Advisory meal estimate for the Carbs dialog (personal build, not part of upstream AAPS).
 *
 * Implemented by the Meal estimator plugin. The Carbs dialog looks it up through the plugin list and
 * only shows the estimate panel while that plugin is enabled, so with the plugin off (or the module left
 * out of the build) the dialog is exactly stock AAPS.
 *
 * Nothing here enters carbs or touches insulin: it returns numbers that the user can copy into the
 * dialog, and the dialog's own confirmation and the master's caps still decide what is recorded.
 */
interface MealEstimator {

    /** Foods to pick from: the AAPS food table (filled by Nightscout food sync), sorted by name. */
    suspend fun foods(): List<FoodChoice>

    /** Foods that match [query], best first, at most [limit]. Works offline. */
    fun search(query: String, foods: List<FoodChoice>, limit: Int = 8): List<FoodChoice>

    /** Carbs now, extended carbs and spread for the picked [lines], using the plugin's settings. */
    fun estimate(lines: List<MealLine>): MealEstimate
}

/** One food from the food table. Grams are per one [portion] of [unit]. */
data class FoodChoice(
    val name: String,
    val category: String?,
    val portion: Double,
    val unit: String,
    val carbs: Double,
    val fat: Double,
    val protein: Double
)

/** A picked food and how many portions of it were eaten. */
data class MealLine(
    val food: FoodChoice,
    val servings: Double
)

data class MealEstimate(
    /** Grams to enter as normal carbs now. */
    val carbsNow: Int,
    /** Fat-protein units: (fat x 9 + protein x 4) / 100. */
    val fpu: Double,
    /** Grams to enter as extended carbs (0 = none). */
    val extendedCarbs: Int,
    /** Hours to spread [extendedCarbs] over (0 when there are none). */
    val extendedHours: Int,
    /** True when the meal is large enough that the user should look at it twice before pressing OK. */
    val needsSecondLook: Boolean,
    /** Plain-language notes to show under the numbers. */
    val notes: List<String>
)
