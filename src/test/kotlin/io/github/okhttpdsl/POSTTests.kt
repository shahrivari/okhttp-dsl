package io.github.okhttpdsl


import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertFailsWith

class POSTTests {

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
    fun `POST with JSON body`() {
        server.enqueue(MockResponse().setBody("""{"status":"ok"}""").setResponseCode(200))

        data class CreatePayment(val amount: Int = 0, val currency: String = "")
        data class PaymentResult(val status: String = "")

        val result: PaymentResult = client.post("/payments") {
            body(CreatePayment(amount = 500, currency = "IRR"))
        }

        assertEquals("ok", result.status)
    }

    @Test
    fun `POST returns deserialized object`() {
        val userJson = """{"id":2,"name":"Bob"}"""
        server.enqueue(MockResponse().setBody(userJson).setResponseCode(200))

        val user: SampleDto = client.post("/users") {
            body(SampleDto(name = "Bob"))
        }

        assertEquals(2, user.id)
        assertEquals("Bob", user.name)
    }


    @Test
    fun `POST without idempotency throws on failure`() {
        server.enqueue(MockResponse().setResponseCode(500))

        val ex = assertFailsWith<HttpStatusException> {
            client.post<SampleDto>("/create") {
                retry {
                    attempts(2)
                    backoffMillis(10)
                }
                body(SampleDto(name = "Test"))
            }
        }

        assertEquals(500, ex.status)
    }

    @Test
    fun `PUT retries safely`() {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setBody("""{"id":1,"name":"Updated"}""").setResponseCode(200))

        val user: SampleDto = client.put("/update") {
            body(SampleDto(id = 1, name = "Updated"))
            retry {
                attempts(2)
                backoffMillis(10)
            }
        }

        assertEquals("Updated", user.name)
    }

    @Test
    fun `body is serialized as JSON`() {
        server.enqueue(MockResponse().setBody("""{"id":0,"name":"Bob"}""").setResponseCode(200))

        client.post<SampleDto>("/users") {
            body(SampleDto(name = "Bob"))
        }

        val request = server.takeRequest()
        assert(request.body.readUtf8().contains("\"name\":\"Bob\""))
    }

    @Test
    fun `POST without body sends empty request body (not null)`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("ok")
                .addHeader("Content-Type", "application/json")
        )

        // Call a POST typed as String (or use postRaw if you exposed it)
        val res: String = client.post("/no-body") {
            // Do NOT set body
        }
        assertEquals("ok", res)

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)

        // If you implemented "empty body for POST/PUT/PATCH", this should be empty string.
        // If you also set JSON media-type, Content-Type may be present.
        assertEquals("", recorded.body.readUtf8())
    }

    @Test
    fun `Generic List Student is deserialized correctly`() {
        data class Student(val id: Int, val name: String)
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
