package io.github.okhttpdsl

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.*
import org.junit.jupiter.api.Assertions.*

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BodyDslTests {

    private lateinit var server: MockWebServer
    private lateinit var client: KHttpClient

    data class Student(val id: Int, val name: String)

    @BeforeEach
    fun setup() {
        server = MockWebServer()
        server.start()
        client = KHttpClient(server.url("/").toString())
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `body dsl builds map and sends JSON`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("ok")
                .addHeader("Content-Type", "application/json")
        )

        val res: String = client.post("/users") {
            body {
                "name" to "alaki"
                "age" to 2
                "active" to true
            }
        }
        assertEquals("ok", res)

        val req = server.takeRequest()
        assertEquals("POST", req.method)

        val sent = req.body.readUtf8()

        // Don't assert exact JSON string ordering unless you guarantee map order in serializer.
        // We verify it is a JSON object and contains expected fields.
        assertTrue(sent.trim().startsWith("{"))
        assertTrue(sent.contains("\"name\""))
        assertTrue(sent.contains("\"alaki\""))
        assertTrue(sent.contains("\"age\""))
        assertTrue(sent.contains("2"))
        assertTrue(sent.contains("\"active\""))
        assertTrue(sent.contains("true"))
    }

    @Test
    fun `POST without body still sends empty body (not null)`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("ok")
                .addHeader("Content-Type", "application/json")
        )

        val res: String = client.post("/no-body") {
            // no body(...)
        }
        assertEquals("ok", res)

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("", req.body.readUtf8()) // your earlier "empty body for POST" behavior
    }

    @Test
    fun `getRaw returns body string`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"x":1}""")
        )

        val body: String? = client.getRaw("/raw") { }
        assertEquals("""{"x":1}""", body)

        val req = server.takeRequest()
        assertEquals("GET", req.method)
    }

    @Test
    fun `getRaw returns empty on 204`() {
        server.enqueue(MockResponse().setResponseCode(204))

        val body: String? = client.getRaw("/no-content") { }
        assertEquals("", body)

        val req = server.takeRequest()
        assertEquals("GET", req.method)
    }

    @Test
    fun `non-2xx throws HttpStatusException and captures body`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":"bad"}""")
        )

        val ex = assertThrows(HttpStatusException::class.java) {
            client.get<String>("/bad") { }
        }
        assertEquals(400, ex.status)
        assertEquals("""{"error":"bad"}""", ex.body)
    }

    @Test
    fun `generic List of Student deserialization works`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""[{"id":1,"name":"A"},{"id":2,"name":"B"}]""")
                .addHeader("Content-Type", "application/json")
        )

        val res: List<Student> = client.get("/students") { }
        assertEquals(2, res.size)
        assertEquals(Student(1, "A"), res[0])
        assertEquals(Student(2, "B"), res[1])
    }
}