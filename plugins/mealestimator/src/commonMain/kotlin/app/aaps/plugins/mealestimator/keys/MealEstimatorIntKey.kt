package app.aaps.plugins.mealestimator.keys

import app.aaps.core.keys.PreferenceType
import app.aaps.core.keys.UnitType
import app.aaps.core.keys.interfaces.BooleanPreferenceKey
import app.aaps.core.keys.interfaces.IntPreferenceKey
import app.aaps.core.keys.interfaces.TextRef

enum class MealEstimatorIntKey(
    override val key: String,
    override val defaultValue: Int,
    override val min: Int,
    override val max: Int,
    override val title: TextRef,
    override val summary: TextRef? = null,
    override val preferenceType: PreferenceType = PreferenceType.TEXT_FIELD,
    override val dependency: BooleanPreferenceKey? = null,
    override val unitType: UnitType = UnitType.NONE,
    override val entries: Map<Int, TextRef> = emptyMap()
) : IntPreferenceKey {

    ExtendedCarbsPerFpu(
        key = "meal_estimator_extended_carbs_per_fpu",
        defaultValue = 10,
        min = 0,
        max = 20,
        title = TextRef.Literal("Extended carbs per fat-protein unit"),
        summary = TextRef.Literal("Grams of extended carbs for each fat-protein unit (100 kcal of fat and protein)"),
        dependency = MealEstimatorBooleanKey.SuggestExtendedCarbs,
        unitType = UnitType.GRAMS
    ),
    ExtendedCarbsCap(
        key = "meal_estimator_extended_carbs_cap",
        defaultValue = 50,
        min = 0,
        max = 100,
        title = TextRef.Literal("Most extended carbs for one meal"),
        dependency = MealEstimatorBooleanKey.SuggestExtendedCarbs,
        unitType = UnitType.GRAMS
    ),
    SmallFpuMeals(
        key = "meal_estimator_small_fpu_meals",
        defaultValue = SMALL_FPU_NO_EXTENDED,
        min = SMALL_FPU_NO_EXTENDED,
        max = SMALL_FPU_ADD_TO_CARBS_NOW,
        title = TextRef.Literal("Meals at 2 fat-protein units or less"),
        summary = TextRef.Literal("Your formula gives these 0 hours. Choose what the panel suggests for them"),
        preferenceType = PreferenceType.LIST,
        dependency = MealEstimatorBooleanKey.SuggestExtendedCarbs,
        entries = mapOf(
            SMALL_FPU_NO_EXTENDED to TextRef.Literal("No extended carbs"),
            SMALL_FPU_ONE_HOUR to TextRef.Literal("Extended carbs over 1 hour"),
            SMALL_FPU_ADD_TO_CARBS_NOW to TextRef.Literal("Add them to carbs now")
        )
    ),
    SecondLookGrams(
        key = "meal_estimator_second_look_grams",
        defaultValue = 100,
        min = 30,
        max = 250,
        title = TextRef.Literal("Ask for a second look above"),
        summary = TextRef.Literal("Total grams (carbs now plus extended) above which the panel asks you to check the meal again"),
        unitType = UnitType.GRAMS
    ),
}

const val SMALL_FPU_NO_EXTENDED = 0
const val SMALL_FPU_ONE_HOUR = 1
const val SMALL_FPU_ADD_TO_CARBS_NOW = 2
