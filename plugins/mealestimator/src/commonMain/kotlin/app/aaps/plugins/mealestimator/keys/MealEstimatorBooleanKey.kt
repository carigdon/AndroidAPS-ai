package app.aaps.plugins.mealestimator.keys

import app.aaps.core.keys.PreferenceType
import app.aaps.core.keys.interfaces.BooleanPreferenceKey
import app.aaps.core.keys.interfaces.TextRef

enum class MealEstimatorBooleanKey(
    override val key: String,
    override val defaultValue: Boolean,
    override val title: TextRef,
    override val summary: TextRef? = null,
    override val preferenceType: PreferenceType = PreferenceType.SWITCH
) : BooleanPreferenceKey {

    SuggestExtendedCarbs(
        key = "meal_estimator_suggest_extended_carbs",
        defaultValue = true,
        title = TextRef.Literal("Suggest extended carbs for fat and protein"),
        summary = TextRef.Literal("Adds extended carbs from fat and protein, 10 g per fat-protein unit by default")
    ),
    SpreadOneStepLonger(
        key = "meal_estimator_spread_one_step_longer",
        defaultValue = false,
        title = TextRef.Literal("Spread extended carbs one step longer"),
        summary = TextRef.Literal("Off: 1, 2 or 3 hours as you dose now. On: 2, 3 or 4 hours")
    ),
    AskAi(
        key = "meal_estimator_ask_ai",
        defaultValue = false,
        title = TextRef.Literal("Ask AI about photos and foods not in your list"),
        summary = TextRef.Literal("Uses your OpenRouter key and a network. Off, or with no signal, the panel works from your food list only")
    ),
}
