package app.aaps.plugins.mealestimator.estimator

import app.aaps.core.interfaces.meal.AiFoodResult
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

/**
 * Sends one lookup to OpenRouter. Every failure (no signal, timeout, bad key, odd answer) becomes
 * [AiFoodResult.Failed] with a plain message, so the Carbs dialog never breaks because of it.
 */
class AiFoodClient(private val http: HttpClient) {

    suspend fun ask(apiKey: String, model: String, description: String, photoJpeg: ByteArray?, listNames: List<String> = emptyList()): AiFoodResult {
        if (apiKey.isBlank()) return AiFoodResult.Failed("Add your OpenRouter key in Meal estimator settings.")
        if (description.isBlank() && photoJpeg == null) return AiFoodResult.Failed("Type a food or add a photo first.")
        return try {
            val response = http.post(AiFoodLookup.ENDPOINT) {
                header(HttpHeaders.Authorization, "Bearer ${apiKey.trim()}")
                header("X-Title", "AAPS meal estimator")
                contentType(ContentType.Application.Json)
                setBody(AiFoodLookup.requestBody(model.ifBlank { AI_MODEL_FALLBACK }, description.trim(), photoJpeg, listNames))
            }
            if (!response.status.isSuccess()) AiFoodResult.Failed(AiFoodLookup.httpErrorMessage(response.status.value))
            else AiFoodLookup.parseResponse(response.bodyAsText())
        } catch (e: CancellationException) {
            throw e
        } catch (_: HttpRequestTimeoutException) {
            AiFoodResult.Failed("No answer from OpenRouter in time. Use your food list or enter carbs by hand.")
        } catch (_: Exception) {
            AiFoodResult.Failed("Couldn't reach OpenRouter. You may be offline. Your food list still works.")
        }
    }

    private companion object {

        const val AI_MODEL_FALLBACK = app.aaps.plugins.mealestimator.keys.AI_DEFAULT_MODEL
    }
}
