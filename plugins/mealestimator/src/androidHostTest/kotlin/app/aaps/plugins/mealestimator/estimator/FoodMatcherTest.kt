package app.aaps.plugins.mealestimator.estimator

import app.aaps.core.interfaces.meal.FoodChoice
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class FoodMatcherTest {

    private fun food(name: String) = FoodChoice(name, "Lose It", 1.0, "serving", 10.0, 1.0, 1.0)

    private val foods = listOf(
        food("Bagel, Plain"),
        food("Everything Bagel"),
        food("Cream Cheese"),
        food("Chicken Caesar Salad"),
        food("Caesar Dressing"),
        food("bagel, plain"), // duplicate name in another case
        food("Pizza, Pepperoni")
    )

    @Test
    fun exactNameComesFirst() {
        assertThat(FoodMatcher.search("bagel plain", foods).first().name).isEqualTo("Bagel, Plain")
    }

    @Test
    fun startsWithBeatsContains() {
        val names = FoodMatcher.search("bagel", foods).map { it.name }
        assertThat(names).containsExactly("Bagel, Plain", "Everything Bagel").inOrder()
    }

    @Test
    fun everyWordCanMatchInAnyOrder() {
        assertThat(FoodMatcher.search("caesar chick", foods).map { it.name }).containsExactly("Chicken Caesar Salad")
    }

    @Test
    fun blankQueryAndNoMatchGiveNothing() {
        assertThat(FoodMatcher.search("   ", foods)).isEmpty()
        assertThat(FoodMatcher.search("sushi", foods)).isEmpty()
    }

    @Test
    fun limitIsRespected() {
        assertThat(FoodMatcher.search("e", foods, limit = 2)).hasSize(2)
    }
}
