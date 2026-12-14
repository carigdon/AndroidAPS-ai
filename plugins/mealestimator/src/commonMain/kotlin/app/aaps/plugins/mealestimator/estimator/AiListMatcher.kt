package app.aaps.plugins.mealestimator.estimator

import app.aaps.core.interfaces.meal.AI_LIST_MATCH_CATEGORY
import app.aaps.core.interfaces.meal.AI_LIST_MAYBE_CATEGORY
import app.aaps.core.interfaces.meal.FoodChoice
import kotlin.math.round

/**
 * Checks each food the AI named against the user's own food list (offline, no AI).
 *
 * - A close match replaces the AI's guess with the user's logged carbs, fat and protein, marked as from their list.
 * - Otherwise the AI's guess stays, and up to [MAX_MAYBES] possible matches from the list are offered right after it,
 *   marked as maybe. The user taps whichever is right; nothing is added without a tap.
 *
 * Names are compared as word sets after dropping filler, size and preparation words, Lose It abbreviations
 * (Lrg, Ckd, Fzn, ...), numbers and plural endings. So "Fairlife Core Power chocolate protein shake" finds
 * "Shake, Core Power Elite 42, Chocolate", "sausage patty" finds "Sausage, Turkey & Pork, Patty, Ckd",
 * and a bare "bagel" offers "Bagel, Plain" as a maybe. "Caesar dressing" does not pick "Chicken Caesar Salad".
 */
object AiListMatcher {

    const val MAX_MAYBES = 2

    private val FILLER = setOf(
        "a", "an", "the", "of", "with", "w", "and", "in", "on", "or", "for", "f", "style",
        "side", "small", "sm", "medium", "med", "large", "lrg", "lg", "regular", "reg", "mini",
        "piece", "pc", "pcs", "cup", "bowl", "slice", "plate", "serving", "portion", "oz", "g", "gram",
        "cooked", "ckd", "frozen", "fzn", "canned", "cnd", "sliced", "slcd", "instant", "inst",
        "drained", "prepared", "prep", "rec", "fresh"
    )

    private const val STRONG_SHARE = 0.75
    private const val MAYBE_SHARE = 2.0 / 3.0

    fun applyFoodList(aiFoods: List<FoodChoice>, foodList: List<FoodChoice>): List<FoodChoice> {
        if (foodList.isEmpty()) return aiFoods
        val indexed = foodList.map { it to words(it.name) }.filter { it.second.isNotEmpty() }.distinctBy { it.first.name.lowercase() }
        return aiFoods.flatMap { ai ->
            val (strong, maybes) = candidates(ai, indexed)
            if (strong != null) listOf(fromList(ai, strong, AI_LIST_MATCH_CATEGORY))
            else listOf(ai) + maybes.map { fromList(ai, it, AI_LIST_MAYBE_CATEGORY) }
        }
    }

    private class Scored(val food: FoodChoice, val shared: Int, val ofSmaller: Double, val jaccard: Double)

    internal fun candidates(ai: FoodChoice, indexed: List<Pair<FoodChoice, Set<String>>>): Pair<FoodChoice?, List<FoodChoice>> {
        val aiWords = words(ai.name)
        if (aiWords.isEmpty()) return null to emptyList()
        val head = headWord(ai.name)
        val scored = indexed.mapNotNull { (food, foodWords) ->
            val shared = (aiWords intersect foodWords).size
            if (shared == 0) null
            else Scored(food, shared, shared.toDouble() / minOf(aiWords.size, foodWords.size), shared.toDouble() / (aiWords union foodWords).size)
        }
        val order = compareByDescending<Scored> { it.ofSmaller }.thenByDescending { it.jaccard }.thenBy { it.food.name.length }
        // Close: the same words, or the same kind of food (the AI name's last word) with at least two shared words
        // that make up most of the shorter name. A sausage, egg and cheese bagel is not a sausage, egg and cheese biscuit.
        val strong = scored
            .filter { it.jaccard == 1.0 || (it.shared >= 2 && it.ofSmaller >= STRONG_SHARE && head != null && head in words(it.food.name)) }
            .sortedWith(order).firstOrNull()?.food
        if (strong != null) return strong to emptyList()
        // Possible: most of the AI's words are in it, or it is the same kind of food: the AI name's last word
        // ("fried egg") is the list name's first word ("Eggs, Scrambled, Lrg"), as Lose It names put the food first.
        val maybes = scored
            .filter { it.shared.toDouble() / aiWords.size >= MAYBE_SHARE || (head != null && head == firstWord(it.food.name)) }
            .sortedWith(compareByDescending<Scored> { it.shared }.thenByDescending { it.jaccard }.thenBy { it.food.name.length })
            .take(MAX_MAYBES)
            .map { it.food }
        return null to maybes
    }

    private fun fromList(ai: FoodChoice, mine: FoodChoice, category: String): FoodChoice {
        val aiGrams = gramsIn(ai.unit)
        val mineInGrams = FoodMatcher.normalize(mine.unit).trim() in setOf("g", "gram", "grams") && mine.portion > 0
        val forWhat = if (category == AI_LIST_MAYBE_CATEGORY) "maybe the AI's ${ai.name}" else "AI saw ${ai.name}, ${ai.unit}"
        if (aiGrams != null && mineInGrams) {
            // Both sides give grams: scale the user's numbers to the AI's portion.
            val factor = (aiGrams / mine.portion).coerceIn(0.1, 10.0)
            fun scale(v: Double) = round(v * factor * 10) / 10
            return mine.copy(
                category = category,
                portion = 1.0,
                unit = "about ${aiGrams.toInt()} g, the AI's portion; $forWhat".take(90),
                carbs = scale(mine.carbs),
                fat = scale(mine.fat),
                protein = scale(mine.protein)
            )
        }
        return mine.copy(category = category, unit = "1 of your servings; $forWhat".take(90))
    }

    private val GRAMS = Regex("""(\d+(?:\.\d+)?)\s*(?:g|grams?)\b""", RegexOption.IGNORE_CASE)

    internal fun gramsIn(portion: String): Double? =
        GRAMS.find(portion)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0 }

    /** The last meaningful word of a name the AI wrote ("fried egg" -> egg), which is usually the kind of food. */
    internal fun headWord(name: String): String? =
        tokens(name).lastOrNull { it !in FILLER && it.length > 1 && it.any(Char::isLetter) }?.let(::stem)

    private fun firstWord(name: String): String? =
        tokens(name).firstOrNull { it !in FILLER && it.length > 1 && it.any(Char::isLetter) }?.let(::stem)

    internal fun words(name: String): Set<String> =
        tokens(name).filter { it.length > 1 && it !in FILLER && it.any(Char::isLetter) }.map(::stem).toSet()

    private fun tokens(name: String): List<String> = FoodMatcher.normalize(name).split(' ').filter { it.isNotEmpty() }

    /** Makes singular and plural spell the same: eggs/egg, tacos/taco, cookies/cookie, berries/berry. */
    private fun stem(word: String): String {
        var w = word
        if (w.length > 4 && (w.endsWith("ches") || w.endsWith("shes") || w.endsWith("oes"))) w = w.dropLast(2)
        else if (w.length > 3 && w.endsWith("s") && !w.endsWith("ss")) w = w.dropLast(1)
        if (w.length > 3 && w.endsWith("y") && w[w.length - 2] !in "aeiou") w = w.dropLast(1) + "ie"
        return w
    }
}
