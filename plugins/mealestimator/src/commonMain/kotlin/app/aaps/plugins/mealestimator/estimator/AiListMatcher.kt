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

    /**
     * Label words that say little about which food it is ("High Protein Milk Shake", "42g High Quality Protein").
     * They still count as shared words, but not toward how many words the AI used, and never as the kind of food.
     */
    private val DESCRIPTORS = setOf(
        "high", "low", "protein", "quality", "natural", "naturally", "flavored", "flavor", "flavour", "original",
        "organic", "light", "lite", "nonfat", "fat", "free", "sugar", "zero", "reduced", "whole", "ready", "drink",
        "beverage", "bottle", "can", "pack", "plus", "extra", "added", "other", "real", "premium", "brand"
    )

    /** Numbers alone or with a unit (42, 42g, 14oz, 340ml): sizes and label claims, not names. */
    private val NUMBER = Regex("""\d+(\.\d+)?(g|mg|oz|fl|ml|l|kcal|cal|ct)?""")

    private const val STRONG_SHARE = 0.75
    private const val MAYBE_SHARE = 2.0 / 3.0

    /**
     * [picks] are the list entries the AI itself named as the same food, one per AI food (or null). A pick is used
     * only when it is word for word an entry of the list and shares a word with what the AI saw; otherwise the
     * word match below decides.
     */
    fun applyFoodList(aiFoods: List<FoodChoice>, foodList: List<FoodChoice>, picks: List<String?> = emptyList()): List<FoodChoice> {
        if (foodList.isEmpty()) return aiFoods
        val indexed = foodList.map { it to words(it.name) }.filter { it.second.isNotEmpty() }.distinctBy { it.first.name.lowercase() }
        return aiFoods.flatMapIndexed { i, ai ->
            aiPick(ai, picks.getOrNull(i), indexed)?.let { return@flatMapIndexed listOf(fromList(ai, it, AI_LIST_MATCH_CATEGORY)) }
            val (strong, maybes) = candidates(ai, indexed)
            if (strong != null) listOf(fromList(ai, strong, AI_LIST_MATCH_CATEGORY))
            else listOf(ai) + maybes.map { fromList(ai, it, AI_LIST_MAYBE_CATEGORY) }
        }
    }

    internal fun aiPick(ai: FoodChoice, pick: String?, indexed: List<Pair<FoodChoice, Set<String>>>): FoodChoice? {
        val wanted = pick?.trim()?.lowercase()?.ifEmpty { null } ?: return null
        val (food, foodWords) = indexed.firstOrNull { it.first.name.trim().lowercase() == wanted } ?: return null
        return food.takeIf { (words(ai.name) intersect foodWords).isNotEmpty() }
    }

    private class Scored(val food: FoodChoice, val shared: Int, val ofSmaller: Double, val jaccard: Double, val ofList: Double)

    internal fun candidates(ai: FoodChoice, indexed: List<Pair<FoodChoice, Set<String>>>): Pair<FoodChoice?, List<FoodChoice>> {
        val aiWords = words(ai.name)
        if (aiWords.isEmpty()) return null to emptyList()
        val head = headWord(ai.name)
        // How many words the AI really used to say which food it is; label descriptors don't count.
        val aiCore = (aiWords - DESCRIPTORS).size.coerceAtLeast(1)
        val scored = indexed.mapNotNull { (food, foodWords) ->
            val shared = (aiWords intersect foodWords).size
            if (shared == 0) null
            else Scored(
                food, shared,
                shared.toDouble() / minOf(aiCore, foodWords.size).coerceAtLeast(1),
                shared.toDouble() / (aiWords union foodWords).size,
                shared.toDouble() / foodWords.size
            )
        }
        val order = compareByDescending<Scored> { it.ofSmaller }.thenByDescending { it.jaccard }.thenBy { it.food.name.length }
        // Close: the same words, or the same kind of food (the AI name's last word) with at least two shared words
        // that make up most of the shorter name. A sausage, egg and cheese bagel is not a sausage, egg and cheese biscuit.
        val strong = scored
            .filter {
                it.jaccard == 1.0 ||
                    (it.shared >= 2 && it.ofSmaller >= STRONG_SHARE && head != null && head in words(it.food.name)) ||
                    // A product named almost word for word: three or more words make up most of the list name.
                    (it.shared >= 3 && it.ofList >= STRONG_SHARE)
            }
            .sortedWith(order).firstOrNull()?.food
        if (strong != null) return strong to emptyList()
        // Possible: most of the AI's words are in it, or it is the same kind of food: the AI name's last word
        // ("fried egg") is the list name's first word ("Eggs, Scrambled, Lrg"), as Lose It names put the food first.
        val maybes = scored
            .filter { it.shared.toDouble() / aiCore >= MAYBE_SHARE || (head != null && head == firstWord(it.food.name)) }
            .sortedWith(compareByDescending<Scored> { it.shared }.thenByDescending { it.jaccard }.thenBy { it.food.name.length })
            .take(MAX_MAYBES)
            .map { it.food }
        if (maybes.isNotEmpty()) return null to maybes
        // Last try, only when nothing else fits: two words that sit together in the list name are both in the AI
        // name, as a product name does ("Core Power" in "Fairlife Core Power milk drink" vs "Shake, Core Power Elite 42").
        val pairMaybes = scored
            .filter { sharesAdjacentPair(aiWords, it.food.name) }
            .sortedWith(compareByDescending<Scored> { it.shared }.thenByDescending { it.jaccard }.thenBy { it.food.name.length })
            .take(MAX_MAYBES)
            .map { it.food }
        return null to pairMaybes
    }

    private fun sharesAdjacentPair(aiWords: Set<String>, listName: String): Boolean =
        meaningful(listName).zipWithNext().any { (a, b) -> a != b && a in aiWords && b in aiWords }

    /**
     * Plain-text lines for the AAPS log, one per AI food: what the AI said, what was picked, and the closest names
     * in the list with their scores, so a missed match can be explained. Reads nothing and changes nothing.
     */
    fun describe(aiFoods: List<FoodChoice>, foodList: List<FoodChoice>, picks: List<String?> = emptyList()): List<String> {
        val indexed = foodList.map { it to words(it.name) }.filter { it.second.isNotEmpty() }.distinctBy { it.first.name.lowercase() }
        val lines = mutableListOf("Checked ${aiFoods.size} AI food(s) against ${indexed.size} food(s) in the list")
        aiFoods.forEachIndexed { i, ai ->
            val aiWords = words(ai.name)
            val pick = picks.getOrNull(i)
            val picked = aiPick(ai, pick, indexed)
            val (strong, maybes) = candidates(ai, indexed)
            val verdict = when {
                picked != null      -> "AI picked from the list: ${picked.name}"
                pick != null        -> "AI picked \"$pick\" but that isn't used (not in the list word for word, or no shared word); " +
                    if (strong != null) "word match: ${strong.name}" else "word match none"
                strong != null      -> "match: ${strong.name}"
                maybes.isNotEmpty() -> "maybe: ${maybes.joinToString(" | ") { it.name }}"
                else                -> "no match"
            }
            val closest = indexed
                .map { (food, fw) -> Triple(food, (aiWords intersect fw).size, fw) }
                .filter { it.second > 0 }
                .sortedWith(compareByDescending<Triple<FoodChoice, Int, Set<String>>> { it.second }.thenBy { it.first.name.length })
                .take(3)
                .joinToString(" | ") { (food, shared, fw) ->
                    "${food.name} (shared $shared of ${aiWords.size} AI words, ${fw.size} list words)"
                }
            lines += "AI said \"${ai.name}\" (${ai.unit}, ${ai.carbs} g carbs); words ${aiWords.sorted()}; kind ${headWord(ai.name)}; " +
                "$verdict; closest: ${closest.ifEmpty { "none share a word" }}"
        }
        return lines
    }

    private fun fromList(ai: FoodChoice, mine: FoodChoice, category: String): FoodChoice {
        val aiGrams = gramsIn(ai.unit)
        val mineInGrams = FoodMatcher.normalize(mine.unit).trim() in setOf("g", "gram", "grams") && mine.portion > 0
        val aiSaw = "AI saw: ${ai.name}" + if (category == AI_LIST_MATCH_CATEGORY) ", ${ai.unit}" else ""
        if (aiGrams != null && mineInGrams) {
            // Both sides give grams: scale the user's numbers to the AI's portion.
            val factor = (aiGrams / mine.portion).coerceIn(0.1, 10.0)
            fun scale(v: Double) = round(v * factor * 10) / 10
            return mine.copy(
                category = category,
                portion = 1.0,
                unit = "$aiSaw · about ${aiGrams.toInt()} g, the AI's portion".take(140),
                carbs = scale(mine.carbs),
                fat = scale(mine.fat),
                protein = scale(mine.protein)
            )
        }
        return mine.copy(category = category, unit = "$aiSaw · 1 of your servings".take(140))
    }

    private val GRAMS = Regex("""(\d+(?:\.\d+)?)\s*(?:g|grams?)\b""", RegexOption.IGNORE_CASE)

    internal fun gramsIn(portion: String): Double? =
        GRAMS.find(portion)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0 }

    /** The last meaningful word of a name the AI wrote ("fried egg" -> egg), which is usually the kind of food. */
    internal fun headWord(name: String): String? {
        val outside = name.replace(Regex("""\([^)]*\)"""), " ")
        val words = meaningful(outside).filter { it !in DESCRIPTORS }
        return (words.lastOrNull() ?: meaningful(outside).lastOrNull())
    }

    private fun firstWord(name: String): String? = meaningful(name).firstOrNull()

    private fun meaningful(name: String): List<String> =
        tokens(name).filter { it !in FILLER && it.length > 1 && it.any(Char::isLetter) && !NUMBER.matches(it) }.map(::stem)

    internal fun words(name: String): Set<String> = meaningful(name).toSet()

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
