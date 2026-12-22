package app.aaps.plugins.mealestimator.estimator

import app.aaps.core.interfaces.meal.AI_FOOD_CATEGORY
import app.aaps.core.interfaces.meal.FoodChoice
import app.aaps.core.interfaces.meal.MealLine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

/**
 * Turns the AI guesses of a recorded meal into Nightscout food records. Pure, so it can be tested without a
 * network. The records go in their own category, so the Lose It food sync (which only touches "Lose It")
 * leaves them alone.
 */
object AiFoodSaver {

    /** Nightscout food category for foods first seen by the AI. */
    const val CATEGORY = "AI"

    private const val MAX_NAME = 80
    private const val MAX_UNIT = 60

    /**
     * The AI guesses among the counted [lines] that are worth saving: not already in the food list by name
     * (ignoring case and spacing), each name once, and with a name and some carbs, fat or protein.
     */
    fun toSave(lines: List<MealLine>, existingNames: Collection<String>): List<FoodChoice> {
        val seen = existingNames.map { key(it) }.toMutableSet()
        return lines.map { it.food }
            .filter { it.category == AI_FOOD_CATEGORY }
            .map { it.copy(name = clean(it.name).take(MAX_NAME), unit = clean(it.unit).take(MAX_UNIT).ifBlank { "portion" }) }
            .filter { it.name.isNotBlank() && (it.carbs > 0 || it.fat > 0 || it.protein > 0) }
            .filter { seen.add(key(it.name)) }
    }

    /**
     * The Nightscout food record for one AI guess. Grams are for one portion as the AI described it (portion 1,
     * the AI's own words as the unit), so it reads like the Lose It entries: one serving of what the AI saw.
     */
    fun record(food: FoodChoice): JsonObject = buildJsonObject {
        put("type", "food")
        put("category", CATEGORY)
        put("subcategory", "")
        put("name", food.name)
        put("portion", 1)
        put("unit", food.unit)
        put("carbs", grams(food.carbs))
        put("fat", grams(food.fat))
        put("protein", grams(food.protein))
        put("energy", 0)
        put("gi", 0)
    }

    /** The v1 food address for the NSClient [nsUrl], or null when it is not an https address. */
    fun foodsUrl(nsUrl: String): String? {
        val base = nsUrl.trim().trimEnd('/')
        if (!base.startsWith("https://") || base.length <= "https://".length) return null
        return "$base/api/v1/food/"
    }

    /** The Nightscout id of the created record, from the answer to the create request, or null. */
    fun createdId(responseBody: String): String? = runCatching {
        val element = Json.parseToJsonElement(responseBody)
        val obj = when (element) {
            is JsonArray  -> element.firstOrNull() as? JsonObject
            is JsonObject -> element
            else          -> null
        }
        (obj?.get("_id") as? JsonPrimitive)?.content?.ifBlank { null }
    }.getOrNull()

    fun grams(value: Double): Int = value.coerceAtLeast(0.0).roundToInt()

    private fun clean(text: String): String = text.trim().replace(Regex("\\s+"), " ")

    private fun key(name: String): String = clean(name).lowercase()
}
