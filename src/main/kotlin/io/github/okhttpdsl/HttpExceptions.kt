package io.github.okhttpdsl

sealed class HttpException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

class HttpStatusException(val status: Int, val body: String?) :
    HttpException("HTTP $status: ${body?.take(1000)}")

class HttpNetworkException(cause: Throwable) :
    HttpException("Network error", cause)

class HttpDeserializationException(
    val body: String?,
    cause: Throwable
) : HttpException("Failed to deserialize response", cause)
