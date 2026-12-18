package app.aaps.plugins.mealestimator.estimator

import app.aaps.core.interfaces.meal.AI_FOOD_CATEGORY
import app.aaps.core.interfaces.meal.AiFoodResult
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test

class AiFoodLookupTest {

    private fun wrap(content: String): String =
        """{"id":"x","choices":[{"message":{"role":"assistant","content":${Json.encodeToString(String.serializer(), content)}}}]}"""

    @Test
    fun readsFoodsFromAnOpenRouterAnswer() {
        val answer = wrap("""{"foods":[{"name":"Pepperoni pizza","portion":"2 slices, about 220 g","carbs":62,"fat":24,"protein":26},{"name":"Side salad","portion":"1 small bowl","carbs":6.4,"fat":9,"protein":2}],"note":"Crust thickness is a guess."}""")
        val result = AiFoodLookup.parseResponse(answer) as AiFoodResult.Foods
        assertThat(result.foods).hasSize(2)
        val pizza = result.foods[0]
        assertThat(pizza.name).isEqualTo("Pepperoni pizza")
        assertThat(pizza.category).isEqualTo(AI_FOOD_CATEGORY)
        assertThat(pizza.portion).isEqualTo(1.0)
        assertThat(pizza.unit).isEqualTo("2 slices, about 220 g")
        assertThat(pizza.carbs).isEqualTo(62.0)
        assertThat(result.foods[1].carbs).isEqualTo(6.0)
        assertThat(result.note).isEqualTo("Crust thickness is a guess.")
    }

    @Test
    fun acceptsJsonInsideCodeFencesOrProse() {
        val result = AiFoodLookup.parseFoods("Here you go:\n```json\n{\"foods\":[{\"name\":\"Apple\",\"portion\":\"1 medium\",\"carbs\":25,\"fat\":0,\"protein\":0}]}\n```")
        assertThat((result as AiFoodResult.Foods).foods.single().name).isEqualTo("Apple")
    }

    @Test
    fun noFoodGivesTheModelsReason() {
        val result = AiFoodLookup.parseFoods("""{"foods":[],"note":"The photo shows a dog."}""")
        assertThat((result as AiFoodResult.Failed).message).isEqualTo("The photo shows a dog.")
    }

    @Test
    fun dropsFoodsWithMissingOrImplausibleCarbs() {
        val result = AiFoodLookup.parseFoods(
            """{"foods":[{"name":"Rice","portion":"1 cup","carbs":45},{"name":"Bad","carbs":-5},{"name":"Huge","carbs":900},{"name":"","carbs":10},{"name":"NoCarbs"}]}"""
        )
        val foods = (result as AiFoodResult.Foods).foods
        assertThat(foods.map { it.name }).containsExactly("Rice")
        assertThat(foods.single().fat).isEqualTo(0.0)
    }

    @Test
    fun refusesATotalThatLooksWrong() {
        val items = (1..3).joinToString(",") { """{"name":"Cake $it","portion":"1","carbs":250}""" }
        assertThat(AiFoodLookup.parseFoods("""{"foods":[$items]}""")).isInstanceOf(AiFoodResult.Failed::class.java)
    }

    @Test
    fun keepsAtMostTenFoodsAndShortNames() {
        val items = (1..15).joinToString(",") { """{"name":"${"x".repeat(100)}$it","carbs":1}""" }
        val foods = (AiFoodLookup.parseFoods("""{"foods":[$items]}""") as AiFoodResult.Foods).foods
        assertThat(foods).hasSize(10)
        assertThat(foods.all { it.name.length <= 60 }).isTrue()
    }

    @Test
    fun garbageIsAPlainFailure() {
        assertThat(AiFoodLookup.parseResponse("<html>busy</html>")).isInstanceOf(AiFoodResult.Failed::class.java)
        assertThat(AiFoodLookup.parseFoods("no json here")).isInstanceOf(AiFoodResult.Failed::class.java)
        assertThat(AiFoodLookup.parseResponse("""{"choices":[]}""")).isInstanceOf(AiFoodResult.Failed::class.java)
    }

    @Test
    fun errorInsideA200IsReported() {
        val result = AiFoodLookup.parseResponse("""{"error":{"code":402,"message":"Insufficient credits"}}""")
        assertThat((result as AiFoodResult.Failed).message).contains("out of credit")
    }

    @Test
    fun requestCarriesModelTextAndPhoto() {
        val body = Json.parseToJsonElement(AiFoodLookup.requestBody("anthropic/claude-sonnet-5.5", "half eaten", byteArrayOf(1, 2, 3))).jsonObject
        assertThat(body["model"]!!.jsonPrimitive.content).isEqualTo("anthropic/claude-sonnet-5.5")
        val messages = body["messages"]!!.jsonArray
        assertThat(messages[0].jsonObject["role"]!!.jsonPrimitive.content).isEqualTo("system")
        val parts = messages[1].jsonObject["content"]!!.jsonArray
        assertThat(parts[0].jsonObject["text"]!!.jsonPrimitive.content).contains("half eaten")
        val url = parts[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content
        assertThat(url).isEqualTo("data:image/jpeg;base64,AQID")
    }

    @Test
    fun typedLookupSendsNoImage() {
        val body = Json.parseToJsonElement(AiFoodLookup.requestBody("m", "chicken burrito", null)).jsonObject
        val parts = body["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        assertThat(parts).hasSize(1)
        assertThat((parts[0] as JsonObject)["text"]!!.jsonPrimitive.content).contains("chicken burrito")
    }

    @Test
    fun httpErrorsArePlain() {
        assertThat(AiFoodLookup.httpErrorMessage(401)).contains("key")
        assertThat(AiFoodLookup.httpErrorMessage(500)).contains("500")
    }

    @Test
    fun sendsTheListNamesAndReadsTheAiPick() {
        val body = AiFoodLookup.requestBody("m", "shake", null, listOf("Shake, Core Power Elite 42, Chocolate", "Bagel, Plain"))
        assertThat(body).contains("Shake, Core Power Elite 42, Chocolate")
        assertThat(body).contains("never force a match")
        assertThat(AiFoodLookup.requestBody("m", "shake", null)).doesNotContain("list_match")
        val result = AiFoodLookup.parseFoods(
            """{"foods":[{"name":"Core Power","portion":"1 bottle","carbs":9,"fat":4,"protein":42,"list_match":"Shake, Core Power Elite 42, Chocolate"},
               {"name":"Banana","portion":"1 medium","carbs":27,"fat":0,"protein":1,"list_match":null}],"note":"ok"}"""
        ) as app.aaps.core.interfaces.meal.AiFoodResult.Foods
        assertThat(result.listPicks).containsExactly("Shake, Core Power Elite 42, Chocolate", null).inOrder()
    }
}
