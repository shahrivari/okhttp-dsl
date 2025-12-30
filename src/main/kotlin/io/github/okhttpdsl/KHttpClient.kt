package io.github.okhttpdsl

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JavaType
import com.fasterxml.jackson.databind.MapperFeature
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.KotlinModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Duration
import kotlin.reflect.jvm.javaType
import kotlin.reflect.typeOf

class KHttpClient(
    baseUrl: String,
    val okHttp: OkHttpClient = defaultOkHttp(),
    val mapper: ObjectMapper = defaultMapper(),
) {

    companion object {
        private val JSON_MEDIA = "application/json".toMediaType()

        fun defaultMapper(): ObjectMapper = jacksonObjectMapper()
            .registerModule(KotlinModule.Builder().build())
            .registerModule(JavaTimeModule())
            .setSerializationInclusion(JsonInclude.Include.NON_NULL)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)

        fun defaultOkHttp() = OkHttpClient.Builder().callTimeout(Duration.ofSeconds(30)).build()
    }

    private val base: HttpUrl = baseUrl.toHttpUrl()

    inline fun <reified T> get(path: String, noinline block: RequestDsl.() -> Unit = {}): T =
        execute(HttpMethod.GET, path, block)

    inline fun <reified T> post(path: String, noinline block: RequestDsl.() -> Unit = {}): T =
        execute(HttpMethod.POST, path, block)

    inline fun <reified T> put(path: String, noinline block: RequestDsl.() -> Unit = {}): T =
        execute(HttpMethod.PUT, path, block)

    inline fun <reified T> patch(path: String, noinline block: RequestDsl.() -> Unit = {}): T =
        execute(HttpMethod.PATCH, path, block)

    inline fun <reified T> delete(path: String, noinline block: RequestDsl.() -> Unit = {}): T =
        execute(HttpMethod.DELETE, path, block)

    fun rawBody(
        method: HttpMethod,
        path: String,
        block: RequestDsl.() -> Unit = {}
    ): String? = executeRaw(method, path, block)

    fun getRaw(path: String, block: RequestDsl.() -> Unit = {}): String? =
        rawBody(HttpMethod.GET, path, block)

    fun postRaw(path: String, block: RequestDsl.() -> Unit = {}): String? =
        rawBody(HttpMethod.POST, path, block)

    inline fun <reified T> deserialize(body: String?): T =
        try {
            when (T::class.java) {
                Unit::class.java -> Unit as T
                String::class.java -> (body ?: "") as T
                else -> {
                    require(body != null) { "Response body is null" }
                    val jt: JavaType = mapper.typeFactory.constructType(typeOf<T>().javaType)
                    mapper.readerFor(jt).readValue<T>(body)
                }
            }
        } catch (ex: Exception) {
            throw HttpDeserializationException(body, ex)
        }

    private fun executeRaw(
        method: HttpMethod,
        path: String,
        block: RequestDsl.() -> Unit
    ): String? {
        val dsl = RequestDsl().apply(block)
        val request = buildRequest(method, path, dsl)

        okHttp.newCall(request).execute().use { response ->
            val body = response.body?.string()

            if (!response.isSuccessful) {
                throw HttpStatusException(response.code, body)
            }

            return body
        }
    }

    inline fun <reified T> execute(
        method: HttpMethod,
        path: String,
        block: RequestDsl.() -> Unit
    ): T {
        val dsl = RequestDsl().apply(block)
        var attempt = 1

        while (attempt <= dsl.retryPolicy.maxAttempts) {
            try {
                val request = buildRequest(method, path, dsl)

                okHttp.newCall(request).execute().use { response ->
                    val bodyString = response.body?.string()

                    if (response.isSuccessful) return deserialize(bodyString)

                    //Idempotency is just allowed for these HTTP commands
                    if (!method.isIdempotent())
                        throw HttpStatusException(response.code, bodyString)

                    if (!dsl.retryPolicy.shouldRetry(attempt, response.code))
                        throw HttpStatusException(response.code, bodyString)
                }
            } catch (ex: IOException) {
                if (!dsl.retryPolicy.shouldRetry(attempt, null)) {
                    throw HttpNetworkException(ex)
                }
            }

            dsl.retryPolicy.backoff(attempt)
            attempt++
        }

        error("Unreachable code!")
    }

    fun buildRequest(method: HttpMethod, path: String, dsl: RequestDsl): Request {
        val url = base.newBuilder()
            .addPathSegments(path.trimStart('/'))
            .apply {
                dsl.query.forEach { (k, v) -> addQueryParameter(k, v) }
            }
            .build()

        val requestBody: RequestBody? =
            dsl.body?.let { mapper.writeValueAsString(it).toRequestBody(JSON_MEDIA) }
                ?: if (method.requiresBody()) "".toRequestBody(JSON_MEDIA) else null

        return Request.Builder()
            .url(url)
            .method(method.name, requestBody)
            .apply {
                dsl.headers.forEach { (k, v) -> addHeader(k, v) }
            }
            .build()
    }
}

