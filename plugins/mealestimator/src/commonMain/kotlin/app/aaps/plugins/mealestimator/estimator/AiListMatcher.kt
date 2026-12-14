package app.aaps.plugins.mealestimator.estimator

import app.aaps.core.interfaces.meal.AI_LIST_MATCH_CATEGORY
import app.aaps.core.interfaces.meal.FoodChoice

/**
 * Checks each food the AI named against the user's own food list (offline, no AI). A close match swaps in the
 * user's logged carbs, fat and protein for one of their servings; anything without a close match keeps the AI's
 * guess. The user still adjusts servings and taps to add, as for any food.
 *
 * Close means: after dropping filler words and plural endings, every word of the shorter name is in the longer
 * one, and the two share more than half their words. So "plain bagel" finds "Bagel, Plain", while "pizza" alone
 * does not pick "Pizza, Pepperoni" and "Caesar dressing" does not pick "Chicken Caesar Salad".
 */
object AiListMatcher {

    private val FILLER = setOf("a", "an", "the", "of", "with", "and", "in", "on", "side", "small", "medium", "large", "piece", "cup", "bowl", "slice", "plate", "serving", "portion", "oz", "g")

    private const val MIN_OVERLAP = 0.5

    fun applyFoodList(aiFoods: List<FoodChoice>, foodList: List<FoodChoice>): List<FoodChoice> {
        if (foodList.isEmpty()) return aiFoods
        val indexed = foodList.map { it to words(it.name) }.filter { it.second.isNotEmpty() }
        return aiFoods.map { ai -> bestMatch(ai, indexed)?.let { fromList(ai, it) } ?: ai }
    }

    internal fun bestMatch(ai: FoodChoice, indexed: List<Pair<FoodChoice, Set<String>>>): FoodChoice? {
        val aiWords = words(ai.name)
        if (aiWords.isEmpty()) return null
        return indexed
            .mapNotNull { (food, foodWords) ->
                val (shorter, longer) = if (aiWords.size <= foodWords.size) aiWords to foodWords else foodWords to aiWords
                if (!longer.containsAll(shorter)) return@mapNotNull null
                val overlap = shorter.size.toDouble() / (aiWords union foodWords).size
                if (overlap <= MIN_OVERLAP) null else Triple(overlap, food.name.length, food)
            }
            .sortedWith(compareByDescending<Triple<Double, Int, FoodChoice>> { it.first }.thenBy { it.second })
            .firstOrNull()?.third
    }

    private fun fromList(ai: FoodChoice, mine: FoodChoice): FoodChoice {
        val aiGrams = gramsIn(ai.unit)
        val mineInGrams = FoodMatcher.normalize(mine.unit).trim() in setOf("g", "gram", "grams") && mine.portion > 0
        if (aiGrams != null && mineInGrams) {
            // Both sides give grams: scale the user's numbers to the AI's portion.
            val factor = (aiGrams / mine.portion).coerceIn(0.1, 10.0)
            fun scale(v: Double) = kotlin.math.round(v * factor * 10) / 10
            return mine.copy(
                category = AI_LIST_MATCH_CATEGORY,
                portion = 1.0,
                unit = "about ${aiGrams.toInt()} g, the AI's portion".take(90),
                carbs = scale(mine.carbs),
                fat = scale(mine.fat),
                protein = scale(mine.protein)
            )
        }
        return mine.copy(
            category = AI_LIST_MATCH_CATEGORY,
            unit = "1 of your servings; AI saw ${ai.unit}".take(90)
        )
    }

    private val GRAMS = Regex("""(\d+(?:\.\d+)?)\s*(?:g|grams?)\b""", RegexOption.IGNORE_CASE)

    internal fun gramsIn(portion: String): Double? =
        GRAMS.find(portion)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0 }

    internal fun words(name: String): Set<String> =
        FoodMatcher.normalize(name).split(' ')
            .filter { it.isNotEmpty() && it !in FILLER && it.any(Char::isLetter) }
            .map { stem(it) }
            .toSet()

    private fun stem(word: String): String = when {
        word.length > 4 && word.endsWith("ies") -> word.dropLast(3) + "y"
        word.length > 4 && (word.endsWith("ches") || word.endsWith("shes") || word.endsWith("oes")) -> word.dropLast(2)
        word.length > 3 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
        else -> word
    }
}
