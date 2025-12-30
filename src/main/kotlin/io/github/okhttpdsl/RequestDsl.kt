package io.github.okhttpdsl

class RequestDsl {
    internal val headers = mutableMapOf<String, String>()
    internal val query = mutableMapOf<String, String>()
    internal var body: Any? = null
    var retryPolicy: RetryPolicy = RetryPolicy()

    fun addHeader(name: String, value: Any) { headers[name] = value.toString() }
    fun addQuery(name: String, value: Any) { query[name] = value.toString() }
    fun body(value: Any) { body = value }

    inline fun <reified T : Any> RequestDsl.body(block: T.() -> Unit) {
        val ctor = T::class.java.getDeclaredConstructor()
        ctor.isAccessible = true
        val b = ctor.newInstance().apply(block)
        body(b)
    }

    fun body(block: BodyMapDsl.() -> Unit) {
        val map = BodyMapDsl().apply(block).build()
        this.body = map
    }

    fun retry(block: RetryBuilder.() -> Unit) {
        retryPolicy = RetryBuilder().apply(block).build()
    }
}

