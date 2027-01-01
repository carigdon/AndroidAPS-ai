package app.aaps.plugins.mealestimator

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restaurant
import app.aaps.core.data.model.FD
import app.aaps.core.data.model.IDs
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
import app.aaps.core.keys.StringKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.plugins.mealestimator.estimator.AiFoodClient
import app.aaps.plugins.mealestimator.estimator.AiFoodSaver
import app.aaps.plugins.mealestimator.estimator.AiListMatcher
import app.aaps.plugins.mealestimator.estimator.FoodMatcher
import app.aaps.plugins.mealestimator.estimator.MealRuleSettings
import app.aaps.plugins.mealestimator.estimator.MealRules
import app.aaps.plugins.mealestimator.estimator.SmallFpuMeals
import app.aaps.plugins.mealestimator.keys.MealEstimatorBooleanKey
import app.aaps.plugins.mealestimator.keys.MealEstimatorIntKey
import app.aaps.plugins.mealestimator.keys.MealEstimatorStringKey
import app.aaps.plugins.mealestimator.keys.SMALL_FPU_ADD_TO_CARBS_NOW
import app.aaps.plugins.mealestimator.keys.SMALL_FPU_ONE_HOUR
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.IntKey
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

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
    private val http by lazy {
        HttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                requestTimeoutMillis = 60_000
            }
        }
    }

    private val aiClient by lazy { AiFoodClient(http) }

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

    override val autoHypoTarget: Boolean
        get() = preferences.get(MealEstimatorBooleanKey.AutoHypoTarget)

    /**
     * Adds the counted AI guesses that are new to the user's Nightscout food list (category "AI"), then to the
     * AAPS food table with the Nightscout id, so they show in the list at once and are not added twice. Uses the
     * NSClient address and token. Offline, or with no token, nothing is saved and the meal is unaffected.
     */
    override suspend fun saveAiFoods(lines: List<MealLine>): Int {
        if (!isEnabled() || !preferences.get(MealEstimatorBooleanKey.SaveAiFoods)) return 0
        val known = runCatching { foods() }.getOrNull() ?: return 0
        val toSave = AiFoodSaver.toSave(lines, known.map { it.name })
        if (toSave.isEmpty()) return 0
        val url = AiFoodSaver.foodsUrl(preferences.get(StringKey.NsClientUrl))
        val token = preferences.get(StringKey.NsClientAccessToken).trim()
        if (url == null || token.isEmpty()) {
            aapsLogger.info(LTag.CORE, "MealEstimator: ${toSave.size} AI food(s) not saved to Nightscout: no NSClient address or token")
            return 0
        }
        var saved = 0
        for (food in toSave) {
            try {
                val response = http.post(url) {
                    parameter("token", token)
                    contentType(ContentType.Application.Json)
                    setBody(AiFoodSaver.record(food).toString())
                }
                if (!response.status.isSuccess()) {
                    aapsLogger.info(LTag.CORE, "MealEstimator: Nightscout refused AI food \"${food.name}\": HTTP ${response.status.value}")
                    continue
                }
                val nsId = AiFoodSaver.createdId(response.bodyAsText())
                if (nsId == null) {
                    // Since 4.0.2 AAPS uploads a local food that has no Nightscout id, which would add this one a
                    // second time. It is in Nightscout already, so the next food load brings it here with its id.
                    saved++
                    aapsLogger.info(LTag.CORE, "MealEstimator: added AI food \"${food.name}\" to Nightscout, it comes back with the next food load")
                    continue
                }
                persistenceLayer.insertOrUpdateFood(
                    FD(
                        name = food.name,
                        category = AiFoodSaver.CATEGORY,
                        subCategory = "",
                        portion = 1.0,
                        carbs = AiFoodSaver.grams(food.carbs),
                        fat = AiFoodSaver.grams(food.fat),
                        protein = AiFoodSaver.grams(food.protein),
                        energy = 0,
                        unit = food.unit,
                        gi = 0,
                        ids = IDs(nightscoutId = nsId)
                    )
                )
                saved++
                aapsLogger.info(LTag.CORE, "MealEstimator: added AI food \"${food.name}\" to Nightscout (id $nsId)")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                aapsLogger.info(LTag.CORE, "MealEstimator: couldn't save AI food \"${food.name}\" to Nightscout: ${e.message}")
            }
        }
        return saved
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
            MealEstimatorStringKey.AiModel,
            MealEstimatorBooleanKey.SaveAiFoods,
            MealEstimatorBooleanKey.AutoHypoTarget
        ),
        icon = pluginDescription.icon
    )
}
