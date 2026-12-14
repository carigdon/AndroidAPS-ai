package app.aaps.plugins.mealestimator

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restaurant
import app.aaps.core.data.plugin.PluginType
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.meal.AiFoodResult
import app.aaps.core.interfaces.meal.FoodChoice
import app.aaps.core.interfaces.meal.MealEstimate
import app.aaps.core.interfaces.meal.MealEstimator
import app.aaps.core.interfaces.meal.MealLine
import app.aaps.core.interfaces.notifications.NotificationManager
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.plugin.PluginBaseWithPreferences
import app.aaps.core.interfaces.plugin.PluginDescription
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.plugins.mealestimator.estimator.AiFoodClient
import app.aaps.plugins.mealestimator.estimator.AiListMatcher
import app.aaps.plugins.mealestimator.estimator.FoodMatcher
import app.aaps.plugins.mealestimator.estimator.MealRuleSettings
import app.aaps.plugins.mealestimator.estimator.MealRules
import app.aaps.plugins.mealestimator.estimator.SmallFpuMeals
import app.aaps.plugins.mealestimator.keys.SMALL_FPU_ADD_TO_CARBS_NOW
import app.aaps.plugins.mealestimator.keys.SMALL_FPU_ONE_HOUR
import app.aaps.plugins.mealestimator.keys.MealEstimatorBooleanKey
import app.aaps.plugins.mealestimator.keys.MealEstimatorIntKey
import app.aaps.plugins.mealestimator.keys.MealEstimatorStringKey
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.IntKey
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout

/**
 * Meal estimator (personal build).
 *
 * Off by default. While enabled, the Carbs dialog shows a "Meal estimate" panel that suggests carbs now and
 * extended carbs from the food table. It never enters carbs by itself, never sets insulin and never talks to
 * the pump: the user copies the numbers in and confirms them in the dialog as usual. Untick the plugin (or
 * leave the module out of settings.gradle) and the Carbs dialog is stock AAPS.
 *
 * Found by the dialog through the plugin list (as Objectives is), so no new graph binding is needed and the
 * desktop and iOS shells, which do not include this module, build unchanged.
 */
@Inject
@SingleIn(AppScope::class)
// Two supertypes (PluginBase and MealEstimator), so the map binding is named, as for the smoothing plugins.
@ContributesIntoMap(AppScope::class, binding = binding<PluginBase>())
@IntKey(905)
class MealEstimatorPlugin(
    aapsLogger: AAPSLogger,
    rh: TextResolver,
    preferences: Preferences,
    private val persistenceLayer: PersistenceLayer,
    notificationManager: NotificationManager
) : PluginBaseWithPreferences(
    pluginDescription = PluginDescription()
        .mainType(PluginType.GENERAL)
        .icon(Icons.Default.Restaurant)
        .pluginName(TextRef.Literal("Meal estimator"))
        .description(TextRef.Literal("Suggests carbs now and extended carbs in the Carbs dialog from your food list. Advisory only: you review and press OK."))
        .preferencesVisibleInSimpleMode(true),
    ownPreferences = MealEstimatorBooleanKey.entries + MealEstimatorIntKey.entries + MealEstimatorStringKey.entries,
    aapsLogger, rh, preferences, notificationManager
), MealEstimator {

    override suspend fun foods(): List<FoodChoice> =
        persistenceLayer.getFoods()
            .filter { it.isValid && it.name.isNotBlank() }
            .map {
                FoodChoice(
                    name = it.name.trim(),
                    category = it.category,
                    portion = it.portion,
                    unit = it.unit,
                    carbs = it.carbs.toDouble(),
                    fat = (it.fat ?: 0).toDouble(),
                    protein = (it.protein ?: 0).toDouble()
                )
            }
            .sortedBy { it.name.lowercase() }

    override fun search(query: String, foods: List<FoodChoice>, limit: Int): List<FoodChoice> =
        FoodMatcher.search(query, foods, limit)

    override fun estimate(lines: List<MealLine>): MealEstimate =
        MealRules.estimate(lines, settings())

    /**
     * The optional AI lookup. Only used when the user turned it on and typed an OpenRouter key; with no key or
     * no signal every call fails softly and the panel keeps working from the food list. Created on first use.
     */
    private val aiClient by lazy {
        AiFoodClient(
            HttpClient {
                install(HttpTimeout) {
                    connectTimeoutMillis = 10_000
                    requestTimeoutMillis = 60_000
                }
            }
        )
    }

    override val aiReady: Boolean
        get() = isEnabled() &&
            preferences.get(MealEstimatorBooleanKey.AskAi) &&
            preferences.get(MealEstimatorStringKey.OpenRouterApiKey).isNotBlank()

    override suspend fun askAi(description: String, photoJpeg: ByteArray?): AiFoodResult {
        if (!aiReady) return AiFoodResult.Failed("The AI lookup is off. Turn it on and add your OpenRouter key in Meal estimator settings.")
        val list = runCatching { foods() }.getOrDefault(emptyList())
        val result = aiClient.ask(
            apiKey = preferences.get(MealEstimatorStringKey.OpenRouterApiKey),
            model = preferences.get(MealEstimatorStringKey.AiModel),
            description = description,
            photoJpeg = photoJpeg,
            // Names only (no numbers), so the AI can say which entry of the list it saw.
            listNames = list.map { it.name }
        )
        if (result !is AiFoodResult.Foods) {
            aapsLogger.info(LTag.CORE, "MealEstimator: AI lookup failed: ${(result as? AiFoodResult.Failed)?.message}")
            return result
        }
        // Written to the AAPS log so a missed match can be explained (Maintenance > Send logs, search "MealEstimator").
        AiListMatcher.describe(result.foods, list, result.listPicks).forEach { aapsLogger.info(LTag.CORE, "MealEstimator: $it") }
        // Swap in the user's own logged numbers for any food the AI named that is in their list.
        return result.copy(foods = AiListMatcher.applyFoodList(result.foods, list, result.listPicks), listSize = list.size)
    }

    internal fun settings() = MealRuleSettings(
        suggestExtendedCarbs = preferences.get(MealEstimatorBooleanKey.SuggestExtendedCarbs),
        extendedCarbsPerFpu = preferences.get(MealEstimatorIntKey.ExtendedCarbsPerFpu),
        extendedCarbsCap = preferences.get(MealEstimatorIntKey.ExtendedCarbsCap),
        spreadOneStepLonger = preferences.get(MealEstimatorBooleanKey.SpreadOneStepLonger),
        secondLookGrams = preferences.get(MealEstimatorIntKey.SecondLookGrams),
        smallFpuMeals = when (preferences.get(MealEstimatorIntKey.SmallFpuMeals)) {
            SMALL_FPU_ONE_HOUR         -> SmallFpuMeals.ONE_HOUR
            SMALL_FPU_ADD_TO_CARBS_NOW -> SmallFpuMeals.ADD_TO_CARBS_NOW
            else                       -> SmallFpuMeals.NO_EXTENDED
        }
    )

    override fun getPreferenceScreenContent() = PreferenceSubScreenDef(
        key = "meal_estimator_settings",
        title = TextRef.Literal("Meal estimator"),
        items = listOf(
            MealEstimatorBooleanKey.SuggestExtendedCarbs,
            MealEstimatorIntKey.ExtendedCarbsPerFpu,
            MealEstimatorIntKey.ExtendedCarbsCap,
            MealEstimatorBooleanKey.SpreadOneStepLonger,
            MealEstimatorIntKey.SmallFpuMeals,
            MealEstimatorIntKey.SecondLookGrams,
            MealEstimatorBooleanKey.AskAi,
            MealEstimatorStringKey.OpenRouterApiKey,
            MealEstimatorStringKey.AiModel
        ),
        icon = pluginDescription.icon
    )
}
