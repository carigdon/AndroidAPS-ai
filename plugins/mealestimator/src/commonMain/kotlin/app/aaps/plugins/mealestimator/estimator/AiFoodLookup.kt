package app.aaps.plugins.mealestimator.estimator

import app.aaps.core.interfaces.meal.AI_FOOD_CATEGORY
import app.aaps.core.interfaces.meal.AiFoodResult
import app.aaps.core.interfaces.meal.FoodChoice
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * The request to and the answer from OpenRouter's chat completions endpoint, as plain functions so they can be
 * tested without a network. Nothing here talks to the pump or enters anything: the result is a list of foods the
 * user can add to the meal, check, and then use or ignore.
 */
object AiFoodLookup {

    const val ENDPOINT = "https://openrouter.ai/api/v1/chat/completions"

    /** Room for the model's reasoning plus a short JSON answer. */
    private const val MAX_TOKENS = 4000

    /** Per food. Anything above is treated as a broken answer, not a meal. */
    private const val MAX_GRAMS_PER_FOOD = 300.0
    private const val MAX_TOTAL_CARBS = 500.0
    private const val MAX_FOODS = 10

    internal val SYSTEM_PROMPT = """
        You estimate the nutrition of a meal for someone with type 1 diabetes who counts carbs.
        Reply with JSON only, no other text, in exactly this shape:
        {"foods":[{"name":"...","portion":"...","carbs":0,"fat":0,"protein":0}],"note":"..."}
        Grams are for the whole portion shown or described, not per 100 g.
        List each distinct food on its own. For a sandwich, burger, wrap or bowl, list the bread or base and each filling
        as separate foods, for example "Bagel", "Sausage patty", "Fried egg", "American cheese slice".
        For a packaged product, put the brand and product name from the label in "name", for example
        "Fairlife Core Power chocolate protein shake", and use the label's nutrition facts when you can read them.
        In "portion", say the amount you assumed, for example "1 cup, about 160 g".
        In "note", give one short sentence on what could make the estimate wrong, such as a hidden sauce or an unclear size.
        If you see no food, reply {"foods":[],"note":"<why>"}.
    """.trimIndent()

    /** At most this many names of the user's list go with a request, so a huge list can't blow up its size. */
    internal const val MAX_LIST_NAMES = 600
    private const val MAX_LIST_CHARS = 30_000

    /** Asks the model to name the matching entry of the user's own list, word for word, or to leave it out. */
    internal fun listPrompt(listNames: List<String>): String? {
        val names = listNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_LIST_NAMES)
        if (names.isEmpty()) return null
        val lines = StringBuilder()
        for (name in names) {
            if (lines.length + name.length > MAX_LIST_CHARS) break
            lines.append("- ").append(name).append('\n')
        }
        return """
            The person keeps their own food list, copied below, with names as their food log writes them
            (food first, then details and abbreviations, for example "Shake, Core Power Elite 42, Chocolate").
            For each food you list, add "list_match" with the entry from this list that is the same food or product,
            copied exactly, even when the wording differs from the label (extra brand words, a missing word like
            "Elite", "42g" written as "42"). Many foods will not be on the list: then use null, and never force a match.
            A similar but different item is not a match: another flavor, another size or protein amount, another brand,
            another variety (an everything bagel is not a plain bagel) or another kind of food. When unsure, use null.
            Their food list:
        """.trimIndent() + "\n" + lines.toString().trimEnd()
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun requestBody(model: String, description: String, photoJpeg: ByteArray?, listNames: List<String> = emptyList()): String {
        val text = when {
            photoJpeg != null && description.isNotBlank() -> "Estimate this meal. The person says: $description"
            photoJpeg != null                             -> "Estimate the meal in this photo."
            else                                          -> "Estimate this food or meal: $description"
        }
        val system = listPrompt(listNames)?.let { SYSTEM_PROMPT + "\n\n" + it } ?: SYSTEM_PROMPT
        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", MAX_TOKENS)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "system")
                    put("content", system)
                }
                addJsonObject {
                    put("role", "user")
                    putJsonArray("content") {
                        addJsonObject {
                            put("type", "text")
                            put("text", text)
                        }
                        if (photoJpeg != null) addJsonObject {
                            put("type", "image_url")
                            putJsonObject("image_url") {
                                put("url", "data:image/jpeg;base64," + Base64.Default.encode(photoJpeg))
                            }
                        }
                    }
                }
            }
        }
        return body.toString()
    }

    /** Plain message for an HTTP error from OpenRouter. */
    fun httpErrorMessage(status: Int): String = when (status) {
        401  -> "OpenRouter turned down the key. Check it in Meal estimator settings."
        402  -> "Your OpenRouter account is out of credit."
        403  -> "OpenRouter refused this request. The photo or text may have been flagged."
        404  -> "OpenRouter doesn't know the model set in Meal estimator settings."
        408  -> "OpenRouter took too long to answer. Try again or use your food list."
        429  -> "OpenRouter is busy. Try again in a minute."
        else -> "OpenRouter answered with error $status. Use your food list or enter carbs by hand."
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Reads OpenRouter's whole response body and returns the foods, checked, or a plain reason. */
    fun parseResponse(responseBody: String): AiFoodResult {
        val root = runCatching { json.parseToJsonElement(responseBody) as? JsonObject }.getOrNull()
            ?: return AiFoodResult.Failed("OpenRouter's answer couldn't be read.")
        (root["error"] as? JsonObject)?.let { error ->
            val code = (error["code"] as? JsonPrimitive)?.content?.toIntOrNull()
            return AiFoodResult.Failed(if (code != null) httpErrorMessage(code) else "OpenRouter reported an error.")
        }
        val message = ((root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("message") as? JsonObject
        val content = (message?.get("content") as? JsonPrimitive)?.content
            ?: return AiFoodResult.Failed("The AI gave no answer. Try again or use your food list.")
        return parseFoods(content)
    }

    /** Reads the model's own reply (the JSON asked for in [SYSTEM_PROMPT], possibly wrapped in other text). */
    fun parseFoods(content: String): AiFoodResult {
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) return AiFoodResult.Failed("The AI's answer wasn't in the expected form. Try again.")
        val obj = runCatching { json.parseToJsonElement(content.substring(start, end + 1)) as? JsonObject }.getOrNull()
            ?: return AiFoodResult.Failed("The AI's answer wasn't in the expected form. Try again.")
        val note = (obj["note"] as? JsonPrimitive)?.content?.trim()?.take(200)?.ifBlank { null }
        val items = (obj["foods"] as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
            .mapNotNull { item -> toFood(item)?.let { it to listMatch(item) } }
            .take(MAX_FOODS)
        val foods = items.map { it.first }
        if (foods.isEmpty()) return AiFoodResult.Failed(note ?: "The AI found no food to estimate.")
        if (foods.sumOf { it.carbs } > MAX_TOTAL_CARBS)
            return AiFoodResult.Failed("The AI's numbers look wrong (over ${MAX_TOTAL_CARBS.toInt()} g carbs). Not used.")
        return AiFoodResult.Foods(foods, note, listPicks = items.map { it.second })
    }

    private fun listMatch(item: JsonObject): String? =
        (item["list_match"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.take(120)?.ifBlank { null }

    private fun toFood(item: JsonObject): FoodChoice? {
        val name = (item["name"] as? JsonPrimitive)?.content?.trim()?.take(60)
        if (name.isNullOrBlank()) return null
        val carbs = grams(item["carbs"]) ?: return null
        val fat = grams(item["fat"]) ?: 0.0
        val protein = grams(item["protein"]) ?: 0.0
        val portion = (item["portion"] as? JsonPrimitive)?.content?.trim()?.take(60)?.ifBlank { null } ?: "portion"
        return FoodChoice(
            name = name,
            category = AI_FOOD_CATEGORY,
            portion = 1.0,
            unit = portion,
            carbs = carbs,
            fat = fat,
            protein = protein
        )
    }

    /** A gram value, rounded to 1 g, or null when missing, not a number, negative or implausibly large. */
    private fun grams(element: Any?): Double? {
        val value = (element as? JsonPrimitive)?.doubleOrNull ?: return null
        if (value.isNaN() || value < 0.0 || value > MAX_GRAMS_PER_FOOD) return null
        return kotlin.math.round(value)
    }
}
