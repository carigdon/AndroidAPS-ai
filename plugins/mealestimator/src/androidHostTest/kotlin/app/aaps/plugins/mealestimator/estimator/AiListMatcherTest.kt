package app.aaps.plugins.mealestimator.estimator

import app.aaps.core.interfaces.meal.AI_FOOD_CATEGORY
import app.aaps.core.interfaces.meal.AI_LIST_MATCH_CATEGORY
import app.aaps.core.interfaces.meal.AI_LIST_MAYBE_CATEGORY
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
    fun aVagueNameKeepsTheAiGuessAndOffersMaybes() {
        val out = AiListMatcher.applyFoodList(listOf(ai("Pizza", 40.0)), list)
        assertThat(out[0].category).isEqualTo(AI_FOOD_CATEGORY)
        assertThat(out.drop(1).map { it.name }).containsExactly("Pizza, Pepperoni")
        assertThat(out[1].category).isEqualTo(AI_LIST_MAYBE_CATEGORY)
        assertThat(out[1].carbs).isEqualTo(36.0)
    }

    // Names below are the shape Lose It uses: head word first, then descriptors and abbreviations.
    private val loseIt = listOf(
        mine("Shake, Core Power Elite 42, Chocolate", 9.0, 4.5, 42.0),
        mine("Bagel, Plain", 48.0, 1.5, 10.0),
        mine("Bagel, Plain, Slcd", 47.0),
        mine("Sausage, Turkey & Pork, Patty, Ckd", 1.0, 9.0, 7.0),
        mine("Eggs, Scrambled, Lrg", 1.0, 7.0, 6.0),
        mine("Cheese, Swiss, Slice", 0.0, 8.0, 8.0),
        mine("Cheese, Cheddar, 1 oz Slice", 0.0, 9.0, 7.0),
        mine("Soda, Coke, Diet", 0.0),
        mine("Bacon, Strips", 0.0, 7.0, 6.0),
        mine("Hot Dog, K.S.", 2.0),
        mine("Chicken Caesar Salad", 12.0),
        mine("Sizzli, Biscuit Sausage Egg & Cheese", 30.0)
    )

    @Test
    fun brandedProductFindsTheLoggedProduct() {
        val out = AiListMatcher.applyFoodList(listOf(ai("Fairlife Core Power chocolate protein shake", 8.0, "1 bottle, 414 ml")), loseIt).single()
        assertThat(out.name).isEqualTo("Shake, Core Power Elite 42, Chocolate")
        assertThat(out.category).isEqualTo(AI_LIST_MATCH_CATEGORY)
        assertThat(out.protein).isEqualTo(42.0)
    }

    @Test
    fun sandwichPartsFindTheLoggedParts() {
        val out = AiListMatcher.applyFoodList(
            listOf(ai("Plain bagel", 55.0), ai("Sausage patty", 1.0), ai("Scrambled egg", 1.0), ai("Swiss cheese slice", 1.0)),
            loseIt
        )
        assertThat(out.map { it.name }).containsExactly(
            "Bagel, Plain", "Sausage, Turkey & Pork, Patty, Ckd", "Eggs, Scrambled, Lrg", "Cheese, Swiss, Slice"
        ).inOrder()
        assertThat(out.map { it.category }.toSet()).containsExactly(AI_LIST_MATCH_CATEGORY)
    }

    @Test
    fun looserSandwichPartsStillOfferTheLoggedParts() {
        val out = AiListMatcher.applyFoodList(listOf(ai("Bagel", 55.0), ai("Fried egg", 1.0), ai("American cheese", 1.0)), loseIt)
        assertThat(out.filter { it.category == AI_FOOD_CATEGORY }.map { it.name }).containsExactly("Bagel", "Fried egg", "American cheese")
        val maybes = out.filter { it.category == AI_LIST_MAYBE_CATEGORY }.map { it.name }
        assertThat(maybes).contains("Bagel, Plain")
        assertThat(maybes).contains("Eggs, Scrambled, Lrg")
        assertThat(maybes).contains("Cheese, Swiss, Slice")
        assertThat(out.filter { it.category == AI_LIST_MAYBE_CATEGORY }.all { it.unit.contains("maybe the AI's") }).isTrue()
    }

    @Test
    fun abbreviationsAndShortTokensDoNotBlockAMatch() {
        val out = AiListMatcher.applyFoodList(listOf(ai("Hot dog", 25.0), ai("Diet Coke", 0.0), ai("Bacon strips", 0.0)), loseIt)
        assertThat(out.map { it.name }).containsExactly("Hot Dog, K.S.", "Soda, Coke, Diet", "Bacon, Strips").inOrder()
    }

    @Test
    fun unrelatedFoodsStayAiGuessesWithNoMaybes() {
        val guesses = listOf(ai("Coffee", 0.0), ai("Banana", 27.0), ai("Ranch dressing", 2.0), ai("Caesar dressing", 3.0))
        assertThat(AiListMatcher.applyFoodList(guesses, loseIt)).isEqualTo(guesses)
    }

    @Test
    fun maybesOnlyComeFromTheSameKindOfFood() {
        val out = AiListMatcher.applyFoodList(listOf(ai("Fried egg", 1.0)), loseIt)
        assertThat(out.drop(1).map { it.name }).containsExactly("Eggs, Scrambled, Lrg")
    }

    @Test
    fun aDifferentBreadIsNotAMatch() {
        val out = AiListMatcher.applyFoodList(listOf(ai("Sausage egg and cheese bagel", 50.0)), loseIt)
        assertThat(out[0].category).isEqualTo(AI_FOOD_CATEGORY)
        assertThat(out.none { it.category == AI_LIST_MATCH_CATEGORY }).isTrue()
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
