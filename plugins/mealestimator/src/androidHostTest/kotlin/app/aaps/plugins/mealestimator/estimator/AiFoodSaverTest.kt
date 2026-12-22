package app.aaps.plugins.mealestimator.estimator

import app.aaps.core.interfaces.meal.AI_FOOD_CATEGORY
import app.aaps.core.interfaces.meal.AI_LIST_MATCH_CATEGORY
import app.aaps.core.interfaces.meal.FoodChoice
import app.aaps.core.interfaces.meal.MealLine
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Test

class AiFoodSaverTest {

    private fun ai(name: String, carbs: Double = 30.0, unit: String = "1 bowl, about 300 g") =
        FoodChoice(name = name, category = AI_FOOD_CATEGORY, portion = 1.0, unit = unit, carbs = carbs, fat = 8.4, protein = 12.6)

    private fun listFood(name: String) =
        FoodChoice(name = name, category = "Lose It", portion = 1.0, unit = "serving", carbs = 20.0, fat = 1.0, protein = 2.0)

    @Test
    fun savesOnlyCountedAiGuessesThatAreNotInTheList() {
        val lines = listOf(
            MealLine(ai("Chicken burrito bowl"), 1.0),
            MealLine(listFood("Banana"), 1.0),
            MealLine(ai("Banana"), 1.0),
            MealLine(ai("Side salad").copy(category = AI_LIST_MATCH_CATEGORY), 1.0)
        )
        val saved = AiFoodSaver.toSave(lines, listOf("Banana", "Coffee"))
        assertThat(saved.map { it.name }).containsExactly("Chicken burrito bowl")
    }

    @Test
    fun theSameNameIsSavedOnceIgnoringCaseAndSpaces() {
        val lines = listOf(MealLine(ai("Pad Thai"), 1.0), MealLine(ai("  pad   thai "), 2.0))
        assertThat(AiFoodSaver.toSave(lines, emptyList()).map { it.name }).containsExactly("Pad Thai")
        assertThat(AiFoodSaver.toSave(lines, listOf("PAD THAI"))).isEmpty()
    }

    @Test
    fun skipsEmptyGuesses() {
        val empty = ai("Water", carbs = 0.0).copy(fat = 0.0, protein = 0.0)
        assertThat(AiFoodSaver.toSave(listOf(MealLine(empty, 1.0)), emptyList())).isEmpty()
    }

    @Test
    fun recordIsOneAiPortionInTheAiCategory() {
        val record = AiFoodSaver.record(AiFoodSaver.toSave(listOf(MealLine(ai("Chicken burrito bowl"), 2.0)), emptyList()).single())
        assertThat((record["category"] as JsonPrimitive).content).isEqualTo("AI")
        assertThat((record["type"] as JsonPrimitive).content).isEqualTo("food")
        assertThat((record["portion"] as JsonPrimitive).content).isEqualTo("1")
        assertThat((record["unit"] as JsonPrimitive).content).isEqualTo("1 bowl, about 300 g")
        assertThat((record["carbs"] as JsonPrimitive).content).isEqualTo("30")
        assertThat((record["fat"] as JsonPrimitive).content).isEqualTo("8")
        assertThat((record["protein"] as JsonPrimitive).content).isEqualTo("13")
    }

    @Test
    fun foodsUrlNeedsHttps() {
        assertThat(AiFoodSaver.foodsUrl("https://my.ns.example/")).isEqualTo("https://my.ns.example/api/v1/food/")
        assertThat(AiFoodSaver.foodsUrl("http://my.ns.example")).isNull()
        assertThat(AiFoodSaver.foodsUrl("")).isNull()
    }

    @Test
    fun readsTheCreatedId() {
        assertThat(AiFoodSaver.createdId("""[{"_id":"abc123","name":"x"}]""")).isEqualTo("abc123")
        assertThat(AiFoodSaver.createdId("""{"_id":"def456"}""")).isEqualTo("def456")
        assertThat(AiFoodSaver.createdId("not json")).isNull()
    }
}
