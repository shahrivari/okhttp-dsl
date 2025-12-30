package io.github.okhttpdsl

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

class ErrorHandlingTests {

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
    fun `Retry triggers on 500`() {
        // First two responses fail
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setBody("""{"id":3,"name":"Carol"}""").setResponseCode(200))

        val user: SampleDto = client.get("/users/3") {
            retry {
                attempts(3)
                backoffMillis(10)
            }
        }

        val request1 = server.takeRequest()
        val request2 = server.takeRequest()
        val request3 = server.takeRequest()

        assertEquals("/users/3", request3.path)
        assertEquals(3, user.id)
        assertEquals("Carol", user.name)
    }

    @Test
    fun `Throws HttpStatusException on 400`() {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"bad request"}"""))

        val ex = assertThrows(HttpStatusException::class.java) {
            client.get<Unit>("/fail")
        }

        assertEquals(400, ex.status)
        assertTrue(ex.body!!.contains("bad request"))
    }


    @Test
    fun `HTTP 4xx throws HttpStatusException`() {
        server.enqueue(MockResponse().setResponseCode(404).setBody("Not Found"))

        val ex = assertFailsWith<HttpStatusException> {
            client.get<SampleDto>("/notfound")
        }

        assertEquals(404, ex.status)
        assertEquals("Not Found", ex.body)
    }

    @Test
    fun `HTTP 5xx retries then throws`() {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setResponseCode(502))
        server.enqueue(MockResponse().setResponseCode(503))

        val ex = assertFailsWith<HttpStatusException> {
            client.get<SampleDto>("/server-error") {
                retry {
                    attempts(3)
                    backoffMillis(10)
                }
            }
        }

        assertEquals(503, ex.status)
    }

    @Test
    fun `network failure retries then throws`() {
        // Shutdown server to simulate network error
        server.shutdown()

        val ex = assertFailsWith<HttpNetworkException> {
            client.get<SampleDto>("/network") {
                retry {
                    attempts(2)
                    backoffMillis(10)
                }
            }
        }

        assert(ex.cause is IOException)
    }

    // ------------------------
    // Retry policy
    // ------------------------

    @Test
    fun `retry succeeds before maxAttempts`() {
        val userJson = """{"id":1,"name":"Alice"}"""
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setBody(userJson).setResponseCode(200))

        val user: SampleDto = client.get("/retry") {
            retry {
                attempts(3)
                backoffMillis(10)
            }
        }

        assertEquals(1, user.id)
        assertEquals("Alice", user.name)
    }

    // ------------------------
    // Idempotency
    // ------------------------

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
    fun `Non-2xx throws HttpStatusException and captures body`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":"bad"}""")
                .addHeader("Content-Type", "application/json")
        )

        val ex = assertThrows(HttpStatusException::class.java) {
            client.get<String>("/bad") { }
        }

        assertEquals(400, ex.status)
        assertEquals("""{"error":"bad"}""", ex.body)
    }

    @Test
    fun `HttpStatusException message is truncated when body is huge (if enabled)`() {
        // Only meaningful if you applied: message uses body.take(2000) or similar.
        val huge = "x".repeat(10_000)

        server.enqueue(
            MockResponse()
                .setResponseCode(500)
                .setBody(huge)
        )

        val ex = assertThrows(HttpStatusException::class.java) {
            client.get<String>("/huge") { }
        }

        assertEquals(500, ex.status)
        assertEquals(10_000, ex.body?.length)

        // If you implemented truncation in the *message*, this should be shorter than full.
        // Adjust 2000 to your actual truncation size.
        assertTrue(ex.message!!.length < huge.length)
    }

    @Test
    fun `GET retries on 500 then succeeds on 200`() {
        server.enqueue(MockResponse().setResponseCode(500).setBody("fail-1"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))

        val res: String = client.get("/retry") {
            // Adapt this section to however you configure retry policy.
            // The goal: maxAttempts=2, and retry on 500.
            retry {
                attempts(2)
                retryOn(500)
                // keep backoff short in tests
                backoffMillis(0)
            }
        }

        assertEquals("ok", res)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `POST does not retry on 500 even if retry configured`() {
        server.enqueue(MockResponse().setResponseCode(500).setBody("fail-1"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("\"ok\"")) // should NOT be consumed

        val ex = assertThrows(HttpStatusException::class.java) {
            client.post<String>("/no-retry-post") {
                retry {
                    attempts(3)
                    retryOn(500)
                    backoffMillis(0)
                }
            }
        }

        assertEquals(500, ex.status)
        assertEquals(1, server.requestCount) // key assertion: no retry for POST
    }

    @Test
    fun `Network error is wrapped as HttpNetworkException when retry exhausted`() {
        // This test needs a client that targets a closed port to force IOException.
        val deadClient = KHttpClient("http://127.0.0.1:1")

        val ex = assertThrows(HttpNetworkException::class.java) {
            deadClient.get<String>("/boom") {
                retry {
                    attempts(1)
                    backoffMillis(0)
                }
            }
        }

        assertNotNull(ex.cause)
        assertTrue(ex.cause is IOException)
    }
}
