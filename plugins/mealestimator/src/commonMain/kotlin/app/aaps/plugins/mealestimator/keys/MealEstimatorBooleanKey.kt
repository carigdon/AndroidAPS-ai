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
        summary = TextRef.Literal("Off: fat-protein units minus 2, in whole hours. On: one hour more")
    ),
    AskAi(
        key = "meal_estimator_ask_ai",
        defaultValue = false,
        title = TextRef.Literal("Ask AI about photos and foods not in your list"),
        summary = TextRef.Literal("Uses your OpenRouter key and a network. Off, or with no signal, the panel works from your food list only")
    ),
    SaveAiFoods(
        key = "meal_estimator_save_ai_foods",
        defaultValue = true,
        title = TextRef.Literal("Add AI-guessed foods to your Nightscout food list"),
        summary = TextRef.Literal("After you record a meal, each counted AI guess not in your list is added in the category \"AI\". Uses your NSClient address and token")
    ),
    AutoHypoTarget(
        key = "meal_estimator_auto_hypo_target",
        defaultValue = false,
        title = TextRef.Literal("Tick the hypo temp target when BG is low"),
        summary = TextRef.Literal("Off: the Carbs dialog leaves it unticked and you tick it yourself. On, or with this plugin off: stock AAPS ticks it for you")
    ),
}
