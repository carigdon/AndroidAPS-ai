package app.aaps.plugins.mealestimator.estimator

import app.aaps.core.interfaces.meal.AI_FOOD_CATEGORY
import app.aaps.core.interfaces.meal.AI_LIST_MATCH_CATEGORY
import app.aaps.core.interfaces.meal.FoodChoice
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class AiListMatcherTest {

    private fun mine(name: String, carbs: Double, fat: Double = 1.0, protein: Double = 1.0) =
        FoodChoice(name, "Lose It", 1.0, "serving", carbs, fat, protein)

    private fun ai(name: String, carbs: Double, portion: String = "1 medium") =
        FoodChoice(name, AI_FOOD_CATEGORY, 1.0, portion, carbs, 2.0, 2.0)

    private val list = listOf(
        mine("Bagel, Plain", 48.0, 1.5, 10.0),
        mine("Everything Bagel", 52.0),
        mine("Cream Cheese", 2.0, 10.0, 2.0),
        mine("Chicken Caesar Salad", 12.0),
        mine("Pizza, Pepperoni", 36.0),
        mine("Blueberries", 21.0)
    )

    @Test
    fun usesTheLoggedNumbersForACloseMatch() {
        val out = AiListMatcher.applyFoodList(listOf(ai("Plain bagel", 55.0, "1 bagel, about 105 g")), list).single()
        assertThat(out.name).isEqualTo("Bagel, Plain")
        assertThat(out.category).isEqualTo(AI_LIST_MATCH_CATEGORY)
        assertThat(out.carbs).isEqualTo(48.0)
        assertThat(out.fat).isEqualTo(1.5)
        assertThat(out.protein).isEqualTo(10.0)
        assertThat(out.unit).contains("1 bagel, about 105 g")
    }

    @Test
    fun keepsTheAiGuessWithoutAMatch() {
        val guess = ai("Pad thai", 80.0)
        assertThat(AiListMatcher.applyFoodList(listOf(guess), list).single()).isEqualTo(guess)
    }

    @Test
    fun aVagueNameDoesNotPickASpecificFood() {
        val guess = ai("Pizza", 40.0)
        assertThat(AiListMatcher.applyFoodList(listOf(guess), list).single().category).isEqualTo(AI_FOOD_CATEGORY)
    }

    @Test
    fun sharedWordsAloneAreNotEnough() {
        val guess = ai("Caesar dressing", 3.0)
        assertThat(AiListMatcher.applyFoodList(listOf(guess), list).single().category).isEqualTo(AI_FOOD_CATEGORY)
    }

    @Test
    fun pluralsCaseAndFillerWordsDoNotMatter() {
        val out = AiListMatcher.applyFoodList(listOf(ai("A cup of blueberry", 20.0), ai("CREAM CHEESE", 1.0)), list)
        assertThat(out.map { it.name }).containsExactly("Blueberries", "Cream Cheese").inOrder()
    }

    @Test
    fun picksTheClosestOfSeveral() {
        val out = AiListMatcher.applyFoodList(listOf(ai("Everything bagel", 60.0)), list).single()
        assertThat(out.name).isEqualTo("Everything Bagel")
    }

    @Test
    fun mixedMealMatchesSomeAndKeepsTheRest() {
        val out = AiListMatcher.applyFoodList(listOf(ai("Chicken caesar salad", 15.0), ai("Garlic bread", 30.0)), list)
        assertThat(out.map { it.category }).containsExactly(AI_LIST_MATCH_CATEGORY, AI_FOOD_CATEGORY).inOrder()
        assertThat(out[0].carbs).isEqualTo(12.0)
        assertThat(out[1].carbs).isEqualTo(30.0)
    }

    @Test
    fun scalesToTheAiPortionWhenBothGiveGrams() {
        val rice = FoodChoice("White Rice, Cooked", "Lose It", 100.0, "g", 28.0, 0.3, 2.7)
        val out = AiListMatcher.applyFoodList(listOf(ai("Cooked white rice", 50.0, "1 cup, about 160 g")), listOf(rice)).single()
        assertThat(out.category).isEqualTo(AI_LIST_MATCH_CATEGORY)
        assertThat(out.carbs).isEqualTo(44.8)
        assertThat(out.protein).isEqualTo(4.3)
        assertThat(out.portion).isEqualTo(1.0)
        assertThat(out.unit).contains("160 g")
    }

    @Test
    fun keepsOneServingWhenGramsCannotBeCompared() {
        val out = AiListMatcher.applyFoodList(listOf(ai("Plain bagel", 55.0, "about 105 g")), list).single()
        assertThat(out.carbs).isEqualTo(48.0)
        assertThat(out.portion).isEqualTo(1.0)
        assertThat(out.unit).startsWith("1 of your servings")
    }

    @Test
    fun emptyListChangesNothing() {
        val guesses = listOf(ai("Plain bagel", 55.0))
        assertThat(AiListMatcher.applyFoodList(guesses, emptyList())).isEqualTo(guesses)
    }
}
