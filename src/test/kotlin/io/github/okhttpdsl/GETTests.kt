package io.github.okhttpdsl

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class GETTests {

    private lateinit var server: MockWebServer
    private lateinit var client: KHttpClient

    @BeforeEach
    fun setup() {
        server = MockWebServer()
        server.start()
        client = KHttpClient(server.url("").toString().removeSuffix("/"))
    }

    @AfterEach
    fun teardown() {
        server.shutdown()
    }

    @Test
    fun `GET returns deserialized object`() {
        val userJson = """{"id":1,"name":"Alice"}"""
        server.enqueue(MockResponse().setBody(userJson).setResponseCode(200))

        val user: SampleDto = client.get("/users/1")

        assertEquals(1, user.id)
        assertEquals("Alice", user.name)
    }

    @Test
    fun `GET with query parameters and headers`() {
        server.enqueue(MockResponse().setBody("""{"id":2,"name":"Bob"}""").setResponseCode(200))

        val user: SampleDto = client.get("/users/2") {
            addQuery("expand", "details")
            addHeader("Authorization", "Bearer token")
        }

        val request = server.takeRequest()
        assertEquals("/users/2?expand=details", request.path)
        assertEquals("Bearer token", request.getHeader("Authorization"))
        assertEquals(2, user.id)
        assertEquals("Bob", user.name)
    }

    @Test
    fun `GET returns Unit for empty response`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))

        val result: Unit = client.get("/ping")

        // No exception means success
        assertEquals(Unit, result)
    }

    @Test
    fun `GET returns raw String when requested`() {
        val bodyText = "Hello, world!"
        server.enqueue(MockResponse().setResponseCode(200).setBody(bodyText))

        val result: String = client.get<String>("/raw")

        assertEquals(bodyText, result)
    }

    @Test
    fun `GET with empty 204 returns Unit`() {
        server.enqueue(MockResponse().setResponseCode(204))

        val result: Unit = client.get("/empty")
        assertEquals(Unit, result)
    }

    @Test
    fun `String response returns raw body`() {
        server.enqueue(MockResponse().setBody("raw-text").setResponseCode(200))
        val result: String = client.get("/raw")
        assertEquals("raw-text", result)
    }


    @Test
    fun `query parameters are sent correctly`() {
        server.enqueue(MockResponse().setBody("""{"id":1,"name":"Alice"}""").setResponseCode(200))

        val user: SampleDto = client.get("/users") {
            addQuery("page", 1)
            addQuery("limit", 10)
        }

        val request = server.takeRequest()
        assert(request.requestUrl!!.queryParameter("page") == "1")
        assert(request.requestUrl!!.queryParameter("limit") == "10")
        assertEquals("Alice", user.name)
    }

    @Test
    fun `headers are sent correctly`() {
        server.enqueue(MockResponse().setBody("""{"id":1,"name":"Alice"}""").setResponseCode(200))

        val user: SampleDto = client.get("/users") {
            addHeader("X-Test", "HeaderValue")
        }

        val request = server.takeRequest()
        assertEquals("HeaderValue", request.getHeader("X-Test"))
    }

    @Test
    fun `rawBody returns response body string for 200`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"x":1}""")
                .addHeader("Content-Type", "application/json")
        )

        // Adapt name if you chose getRaw/postRaw/rawBody
        val body = client.getRaw("/raw") { }
        assertEquals("""{"x":1}""", body)

        val req = server.takeRequest()
        assertEquals("GET", req.method)
    }

    @Test
    fun `rawBody returns null for 204 No Content`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(204)
        )

        val body = client.getRaw("/no-content") { }
        assertEquals("", body)

        val req = server.takeRequest()
        assertEquals("GET", req.method)
    }

    @Test
    fun `204 No Content deserializes to Unit`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(204)
        )

        val r: Unit = client.get("/unit") { }
        assertEquals(Unit, r)

        val req = server.takeRequest()
        assertEquals("GET", req.method)
    }

}
