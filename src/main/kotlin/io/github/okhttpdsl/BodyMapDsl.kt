package io.github.okhttpdsl

class BodyMapDsl {

    private val map = LinkedHashMap<String, Any>()

    infix fun String.to(value: Any) {
        map[this] = value
    }

    fun build(): Map<String, Any> = map
}