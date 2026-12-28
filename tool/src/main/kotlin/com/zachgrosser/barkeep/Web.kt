package com.zachgrosser.barkeep

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// Like runCatching, but doesn't swallow cancellation.
internal suspend fun <T> webCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

class LookupException(message: String) : Exception(message)

// Both databases ask for a User-Agent that says who we are.
internal val webClient = HttpClient(OkHttp) {
    install(HttpTimeout) {
        connectTimeoutMillis = 10_000
        requestTimeoutMillis = 25_000
    }
    defaultRequest {
        header(HttpHeaders.UserAgent, "LightPhoneBarkeep/${BuildConfig.VERSION_NAME} ( https://$SOURCE_CODE_URL )")
    }
    expectSuccess = false
}

private val webJson = Json { ignoreUnknownKeys = true }

private fun JsonObject.string(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

private fun parseObject(body: String): JsonObject? = runCatching { webJson.parseToJsonElement(body) as? JsonObject }.getOrNull()

// What a shop or a database calls the thing with this barcode.
data class Product(val name: String, val size: String = "")

object BarcodeLookup {

    // Open Food Facts first, since it has no daily limit. null when neither knows it.
    suspend fun find(code: String): Result<Product?> = webCall { webCall { openFoodFacts(code) }.getOrNull() ?: upcItemDb(code) }

    fun message(error: Throwable): String = when (error) {
        is LookupException -> error.message.orEmpty()
        is IOException -> "Couldn't look that up. Check the phone is online, or type the name instead."
        else -> "Something went wrong looking that up. Type the name instead."
    }

    private suspend fun openFoodFacts(code: String): Product? {
        val response = webClient.get("https://world.openfoodfacts.org/api/v2/product/$code.json") {
            parameter("fields", "product_name,brands,quantity")
        }
        if (response.status == HttpStatusCode.NotFound) return null
        if (!response.status.isSuccess()) throw IOException("Open Food Facts answered ${response.status.value}")
        return parseOpenFoodFacts(response.bodyAsText())
    }

    fun parseOpenFoodFacts(body: String): Product? {
        val product = parseObject(body)?.get("product") as? JsonObject ?: return null
        val name = product.string("product_name").ifEmpty { return null }
        val brand = product.string("brands").substringBefore(',').trim()
        // "Lagavulin 16 ans" already has the brand in it, "London Dry Gin" doesn't.
        val hasBrand = Fuzzy.tokens(brand).all { it in Fuzzy.tokens(name) }
        return Product(if (hasBrand) name else "$brand $name", size = product.string("quantity"))
    }

    // UPCitemdb's free plan: no key, about 100 lookups a day for each internet connection.
    private suspend fun upcItemDb(code: String): Product? {
        val response = webClient.get("https://api.upcitemdb.com/prod/trial/lookup") { parameter("upc", code) }
        return when {
            response.status == HttpStatusCode.TooManyRequests ->
                throw LookupException("Too many barcodes looked up from this connection today. Type the name instead.")
            response.status == HttpStatusCode.NotFound || response.status == HttpStatusCode.BadRequest -> null
            !response.status.isSuccess() -> throw IOException("UPCitemdb answered ${response.status.value}")
            else -> parseUpcItemDb(response.bodyAsText())
        }
    }

    fun parseUpcItemDb(body: String): Product? {
        val item = (parseObject(body)?.get("items") as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        val name = item.string("title").ifEmpty { return null }
        return Product(name, size = item.string("size"))
    }
}
