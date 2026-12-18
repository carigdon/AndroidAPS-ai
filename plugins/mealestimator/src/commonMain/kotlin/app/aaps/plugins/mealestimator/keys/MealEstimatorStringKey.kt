package app.aaps.plugins.mealestimator.keys

import app.aaps.core.keys.interfaces.BooleanPreferenceKey
import app.aaps.core.keys.interfaces.StringPreferenceKey
import app.aaps.core.keys.interfaces.TextRef

enum class MealEstimatorStringKey(
    override val key: String,
    override val defaultValue: String,
    override val title: TextRef,
    override val summary: TextRef? = null,
    override val isPassword: Boolean = false,
    override val isPin: Boolean = false,
    override val dependency: BooleanPreferenceKey? = null,
    override val exportable: Boolean = true
) : StringPreferenceKey {

    // Typed in by the owner of the phone. Masked, and left out of settings exports so it never ends up in a
    // backup file or in Nightscout.
    OpenRouterApiKey(
        key = "meal_estimator_openrouter_key",
        defaultValue = "",
        title = TextRef.Literal("OpenRouter API key"),
        summary = TextRef.Literal("From openrouter.ai, Keys. Each lookup is charged to your OpenRouter credit"),
        isPassword = true,
        dependency = MealEstimatorBooleanKey.AskAi,
        exportable = false
    ),
    AiModel(
        key = "meal_estimator_ai_model",
        defaultValue = AI_DEFAULT_MODEL,
        title = TextRef.Literal("AI model on OpenRouter"),
        summary = TextRef.Literal("Model id as OpenRouter lists it. Default $AI_DEFAULT_MODEL"),
        dependency = MealEstimatorBooleanKey.AskAi
    ),
    ;
}

const val AI_DEFAULT_MODEL = "anthropic/claude-sonnet-5.5"
