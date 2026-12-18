package app.aaps.plugins.mealestimator.estimator

import app.aaps.core.interfaces.meal.FoodChoice
import app.aaps.core.interfaces.meal.MealLine
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class MealRulesTest {

    private fun food(name: String, carbs: Double, fat: Double, protein: Double) =
        FoodChoice(name = name, category = "Lose It", portion = 1.0, unit = "serving", carbs = carbs, fat = fat, protein = protein)

    @Test
    fun fpuIsFatTimesNinePlusProteinTimesFourOverHundred() {
        assertThat(MealRules.fpu(20.0, 25.0)).isWithin(1e-9).of(2.8)
        assertThat(MealRules.fpu(-5.0, 10.0)).isWithin(1e-9).of(0.4)
    }

    @Test
    fun spreadIsFpuMinusTwoInWholeHours() {
        assertThat(MealRules.spreadHours(2.0, false)).isEqualTo(0)
        assertThat(MealRules.spreadHours(2.4, false)).isEqualTo(0)
        assertThat(MealRules.spreadHours(2.5, false)).isEqualTo(1)
        assertThat(MealRules.spreadHours(3.28, false)).isEqualTo(1)
        assertThat(MealRules.spreadHours(4.6, false)).isEqualTo(3)
        assertThat(MealRules.spreadHours(6.0, false)).isEqualTo(4)
        assertThat(MealRules.spreadHours(6.0, true)).isEqualTo(5)
        assertThat(MealRules.spreadHours(1.0, true)).isEqualTo(0)
        assertThat(MealRules.spreadHours(30.0, false)).isEqualTo(10)
    }

    @Test
    fun pizzaNightGivesCarbsNowAndExtendedCarbs() {
        // 2 slices: 36 g carbs, 12 g fat, 14 g protein each -> 72 g now, FPU 2*(108+56)/100 = 3.28
        val e = MealRules.estimate(listOf(MealLine(food("Pizza slice", 36.0, 12.0, 14.0), 2.0)))
        assertThat(e.carbsNow).isEqualTo(72)
        assertThat(e.fpu).isWithin(1e-9).of(3.3)
        assertThat(e.extendedCarbs).isEqualTo(33)
        assertThat(e.extendedHours).isEqualTo(1)
        // 72 + 33 = 105 g in all, over the 100 g second look
        assertThat(e.needsSecondLook).isTrue()
    }

    @Test
    fun extendedCarbsAreCappedAndSaySo() {
        // Steak dinner: FPU = (40*9 + 60*4)/100 = 6.0 -> 60 g, capped at 50, spread 6 - 2 = 4 h
        val e = MealRules.estimate(listOf(MealLine(food("Steak dinner", 20.0, 40.0, 60.0), 1.0)))
        assertThat(e.extendedCarbs).isEqualTo(50)
        assertThat(e.extendedHours).isEqualTo(4)
        assertThat(e.notes.joinToString()).contains("capped at 50 g")
    }

    @Test
    fun oneStepLongerAddsAnHour() {
        val e = MealRules.estimate(
            listOf(MealLine(food("Steak dinner", 20.0, 40.0, 60.0), 1.0)),
            MealRuleSettings(spreadOneStepLonger = true)
        )
        assertThat(e.extendedHours).isEqualTo(5)
    }

    @Test
    fun smallFatAndProteinLeaveNoExtendedCarbs() {
        // FPU = (2*9 + 1*4)/100 = 0.22, at or under 2 FPU -> 0 hours
        val e = MealRules.estimate(listOf(MealLine(food("Apple", 25.0, 2.0, 1.0), 1.0)))
        assertThat(e.carbsNow).isEqualTo(25)
        assertThat(e.extendedCarbs).isEqualTo(0)
        assertThat(e.extendedHours).isEqualTo(0)
    }

    @Test
    fun twoFpuOrLessGivesNoExtendedCarbs() {
        // 20 g fat: FPU = 1.8 -> the formula gives 0 hours
        val e = MealRules.estimate(listOf(MealLine(food("Buttered toast", 30.0, 20.0, 0.0), 1.0)))
        assertThat(e.fpu).isWithin(1e-9).of(1.8)
        assertThat(e.extendedCarbs).isEqualTo(0)
        assertThat(e.extendedHours).isEqualTo(0)
    }

    @Test
    fun smallMealCanGetOneHour() {
        val toast = listOf(MealLine(food("Buttered toast", 30.0, 20.0, 0.0), 1.0))
        val e = MealRules.estimate(toast, MealRuleSettings(smallFpuMeals = SmallFpuMeals.ONE_HOUR))
        assertThat(e.carbsNow).isEqualTo(30)
        assertThat(e.extendedCarbs).isEqualTo(18)
        assertThat(e.extendedHours).isEqualTo(1)
        val longer = MealRules.estimate(toast, MealRuleSettings(smallFpuMeals = SmallFpuMeals.ONE_HOUR, spreadOneStepLonger = true))
        assertThat(longer.extendedHours).isEqualTo(2)
    }

    @Test
    fun smallMealCanAddToCarbsNow() {
        val e = MealRules.estimate(
            listOf(MealLine(food("Buttered toast", 30.0, 20.0, 0.0), 1.0)),
            MealRuleSettings(smallFpuMeals = SmallFpuMeals.ADD_TO_CARBS_NOW)
        )
        assertThat(e.carbsNow).isEqualTo(48)
        assertThat(e.extendedCarbs).isEqualTo(0)
        assertThat(e.extendedHours).isEqualTo(0)
        assertThat(e.notes.joinToString()).contains("18 g for fat and protein")
    }

    @Test
    fun smallMealChoicesIgnoreAFewGrams() {
        // Apple: FPU 0.22 -> 2 g, under the 5 g floor, so nothing is added whatever the choice
        val apple = listOf(MealLine(food("Apple", 25.0, 2.0, 1.0), 1.0))
        val e = MealRules.estimate(apple, MealRuleSettings(smallFpuMeals = SmallFpuMeals.ADD_TO_CARBS_NOW))
        assertThat(e.carbsNow).isEqualTo(25)
        assertThat(MealRules.estimate(apple, MealRuleSettings(smallFpuMeals = SmallFpuMeals.ONE_HOUR)).extendedCarbs).isEqualTo(0)
    }

    @Test
    fun extendedCarbsCanBeTurnedOff() {
        val e = MealRules.estimate(
            listOf(MealLine(food("Pizza slice", 36.0, 12.0, 14.0), 2.0)),
            MealRuleSettings(suggestExtendedCarbs = false)
        )
        assertThat(e.carbsNow).isEqualTo(72)
        assertThat(e.extendedCarbs).isEqualTo(0)
    }

    @Test
    fun largeMealAsksForASecondLook() {
        val e = MealRules.estimate(
            listOf(
                MealLine(food("Pasta", 75.0, 5.0, 12.0), 1.0),
                MealLine(food("Garlic bread", 30.0, 10.0, 5.0), 1.0)
            )
        )
        // 105 g now > 100
        assertThat(e.carbsNow).isEqualTo(105)
        assertThat(e.needsSecondLook).isTrue()
        assertThat(e.notes.joinToString()).contains("Large meal")
    }

    @Test
    fun servingsScaleAndZeroServingsAreIgnored() {
        val e = MealRules.estimate(
            listOf(
                MealLine(food("Rice", 45.0, 0.5, 4.0), 1.5),
                MealLine(food("Cake", 60.0, 20.0, 4.0), 0.0)
            )
        )
        assertThat(e.carbsNow).isEqualTo(68) // 67.5 rounds up
        assertThat(e.extendedCarbs).isEqualTo(0)
    }

    @Test
    fun foodsWithoutFatOrProteinAreNamed() {
        val e = MealRules.estimate(listOf(MealLine(food("Mystery bar", 30.0, 0.0, 0.0), 1.0)))
        assertThat(e.notes.joinToString()).contains("Mystery bar")
    }

    @Test
    fun emptyMealIsAllZero() {
        val e = MealRules.estimate(emptyList())
        assertThat(e.carbsNow).isEqualTo(0)
        assertThat(e.extendedCarbs).isEqualTo(0)
        assertThat(e.needsSecondLook).isFalse()
        assertThat(e.notes).isEmpty()
    }
}
