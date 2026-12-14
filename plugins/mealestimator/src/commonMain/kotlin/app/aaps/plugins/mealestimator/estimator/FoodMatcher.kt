package app.aaps.plugins.mealestimator.estimator

import app.aaps.core.interfaces.meal.FoodChoice

/**
 * Offline food search over the food table. Order: exact name, name starts with the query, every word of
 * the query starts a word of the name, then the name contains the query. Ties go to the shorter name.
 */
object FoodMatcher {

    fun search(query: String, foods: List<FoodChoice>, limit: Int = 8): List<FoodChoice> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val qWords = q.split(' ')
        return foods
            .mapNotNull { food ->
                val name = normalize(food.name)
                val words = name.split(' ')
                val rank = when {
                    name == q                                                  -> 0
                    name.startsWith(q)                                         -> 1
                    qWords.all { qw -> words.any { it.startsWith(qw) } }      -> 2
                    name.contains(q)                                           -> 3
                    else                                                       -> null
                }
                rank?.let { Triple(it, name.length, food) }
            }
            .sortedWith(compareBy({ it.first }, { it.second }, { it.third.name.lowercase() }))
            .distinctBy { normalize(it.third.name) }
            .take(limit.coerceAtLeast(0))
            .map { it.third }
    }

    internal fun normalize(text: String): String =
        text.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
            .split(' ').filter { it.isNotEmpty() }.joinToString(" ")
}
