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

    /**
     * True when the optional AI lookup is switched on and has a key. False (the default) means the panel works
     * from the food list only, offline, exactly as without the lookup.
     */
    val aiReady: Boolean get() = false

    /**
     * Asks the AI for the carbs, fat and protein of a meal from a short [description], a [photoJpeg], or both.
     * Needs a network; any failure comes back as [AiFoodResult.Failed] with a plain message, never an exception,
     * so the dialog keeps working. The foods it returns are guesses for the user to check, with
     * [FoodChoice.category] set to [AI_FOOD_CATEGORY].
     */
    suspend fun askAi(description: String, photoJpeg: ByteArray?): AiFoodResult =
        AiFoodResult.Failed("The AI lookup is off.")

    /**
     * Whether the Carbs dialog may tick the hypo temp target by itself when BG is low. True is stock AAPS, and
     * is what the dialog does while this plugin is off.
     */
    val autoHypoTarget: Boolean get() = true

    /**
     * After a meal was recorded: adds each AI guess among the counted [lines] that is not in the food list yet
     * to the user's Nightscout food list (and the AAPS food table). Needs a network and the Nightscout token;
     * any failure is logged and skipped, never thrown. Returns how many foods were added.
     */
    suspend fun saveAiFoods(lines: List<MealLine>): Int = 0
}

/** Category given to foods that came from the AI lookup, so the panel can mark them as guesses. */
const val AI_FOOD_CATEGORY = "AI estimate"

/**
 * Category of a food the AI named that was found in the user's own food list: the numbers are the user's
 * logged numbers for one of their servings; only the portion is the AI's view. [FoodChoice.unit] says what
 * the AI saw.
 */
const val AI_LIST_MATCH_CATEGORY = "From your list"

/**
 * Category of a food from the user's own list offered as a possible match for something the AI named, when no
 * close match was found. Shown beside the AI's guess so the user can pick either; never used without a tap.
 */
const val AI_LIST_MAYBE_CATEGORY = "Maybe from your list"

sealed class AiFoodResult {

    /** One entry per food the AI saw, grams for the whole portion ([FoodChoice.portion] 1). */
    data class Foods(
        val foods: List<FoodChoice>,
        val note: String?,
        /** For each food, the entry of the user's own list that the AI said is the same food, or null. */
        val listPicks: List<String?> = emptyList(),
        /** How many foods of the user's list the answer was checked against; -1 when not checked. */
        val listSize: Int = -1
    ) : AiFoodResult()

    /** Plain-language reason, shown in the panel. */
    data class Failed(val message: String) : AiFoodResult()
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
