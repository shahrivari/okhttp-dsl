package io.github.okhttpdsl

enum class HttpMethod {
    GET, POST, PUT, DELETE, PATCH;

    fun requiresBody(): Boolean = this == POST || this == PUT || this == PATCH

    fun isIdempotent(): Boolean = this == GET || this == PUT || this == DELETE

}