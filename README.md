# KHttpClient

A small, **type-safe, blocking HTTP client DSL** built on top of **OkHttp** and **Jackson**.

Designed for backend services that want:
- predictable behavior
- explicit configuration
- strong typing
- a clean Kotlin DSL

No coroutines. No magic retries. No hidden interceptors.

---

## ✨ Features

- Clean Kotlin DSL over OkHttp
- Type-safe JSON deserialization using Jackson
- Generic support (`List<T>`, `Map<K,V>`, etc.)
- Explicit, opt-in retry policy
- Safe handling of `204 No Content`
- Raw body access (no deserialization)
- Correct handling of POST / PUT / PATCH without body
- Minimal, auditable API surface

---

## 📦 Installation (JitPack)

### 1. Add JitPack repository

#### Gradle (Kotlin DSL)

```kotlin
repositories {
    mavenCentral()
    maven("https://jitpack.io")
}
```

#### Gradle (Groovy)

```groovy
repositories {
    mavenCentral()
    maven { url 'https://jitpack.io' }
}
```

---

### 2. Add dependency

```kotlin
dependencies {
    implementation("com.github.shahrivari:okhttp-dsl:0.1.0")
}
```

---

## 🚀 Quick Start

```kotlin
val client = KHttpClient("https://api.example.com")
```

---

## 🔹 Simple GET (typed)

```kotlin
data class User(val id: Long, val name: String)

val user: User = client.get("/users/1")
```

---

## 🧱 Request DSL

Each request is configured using a small DSL block.

```kotlin
client.get<User>("/users/1") {
    header("Authorization", "Bearer token")
    query("verbose", "true")
}
```

### Available DSL options

```kotlin
header(name, value)
query(name, value)
body(anySerializableObject)
retry { ... }
```

---

## 📤 POST / PUT / PATCH (JSON)

```kotlin
client.post<User>("/users") {
    body(CreateUserRequest("Alice"))
}
```

If no body is provided, an **empty JSON body** is sent automatically to avoid OkHttp errors.

---

## 🧪 Generic Responses

Generic types work out of the box:

```kotlin
val users: List<User> = client.get("/users")
```

No `TypeReference`, no boilerplate.

---

## 🧾 Raw Body Access

Use this when you don’t want deserialization.

```kotlin
val body: String? = client.getRaw("/health")
```

- Returns `null` for `204 No Content`
- Throws on non-2xx responses

---

## ⚠️ Error Handling

### HTTP errors

Non-2xx responses throw:

```kotlin
HttpStatusException(
    status: Int,
    body: String?
)
```

```kotlin
try {
    client.get<User>("/users/404")
} catch (e: HttpStatusException) {
    println(e.status)
    println(e.body)
}
```

Exception messages truncate large bodies to avoid log pollution.

---

### Network errors

IO / connection failures throw:

```kotlin
HttpNetworkException(cause)
```

---

## 🔁 Retry Support (Explicit)

Retries are **disabled by default**.

```kotlin
client.get<String>("/unstable") {
    retry {
        maxAttempts = 3
        retryOnStatusCodes = setOf(500, 502, 503)
        backoffMillis = 200
    }
}
```

### Retry rules

- GET / PUT / DELETE → retryable
- POST → never retried (even if configured)
- No hidden retries

---

## 🧠 Design Philosophy

- Blocking by design (ideal for service-to-service calls)
- Explicit over implicit
- Small surface area
- Easy to reason about in production

---

## ❌ Non-Goals

- Coroutines / suspend APIs
- Reactive streams
- Automatic pagination
- Hidden retries or caching

---

## 🧱 Body DSL (Map-based)

For dynamic JSON payloads, **KHttpClient** provides a simple **Map-based body DSL**.

This is useful when:
- the request shape is small or dynamic
- you don’t want to define a DTO
- you need to explicitly send `null` values

---

### Basic usage

```kotlin
client.post("/users") {
    body {
        "name" to "alaki"
        "age" to 2
        "active" to true
    }
}
```

This produces the following JSON body:

```json
{
  "name": "alaki",
  "age": 2,
  "active": true
}
```

---

### Sending `null` values

`null` values are not permitted by default in Jackson serialization. However, if you want to have nulls you should override mapper:

```kotlin
client.post("/users") {
    body {
        "name" to "alaki"
        "note" to null
    }
}
```

```json
{
  "name": "alaki",
  "note": null
}
```

This behavior is guaranteed by the client’s internal Jackson configuration
(`JsonInclude.Include.ALWAYS`).

---

### Mixing with other DSL options

The body DSL works seamlessly with headers, query parameters, and retry configuration:

```kotlin
client.post("/users") {
    header("Authorization", "Bearer token")
    query("notify", "true")

    body {
        "name" to "alaki"
        "age" to 2
    }

    retry {
        maxAttempts = 3
        retryOnStatusCodes = setOf(500, 502)
    }
}
```

---

### Notes & limitations

- The DSL builds a `Map<String, Any?>`
- Nested objects are **not** created by the DSL itself
- For nested JSON, use DTOs or provide a nested `Map` manually

Example with manual nesting:

```kotlin
body {
    "user" to mapOf(
        "name" to "alaki",
        "age" to 2
    )
}
```

---

### When to use this DSL

Use the Map-based body DSL when:
- the payload is small and ad-hoc
- you want fast iteration without creating DTOs
- explicit `null` fields matter

For larger or stable schemas, prefer **typed request bodies**.

## 🧪 Testing

Tested using **OkHttp MockWebServer**.

Covered scenarios:
- empty POST body
- rawBody handling
- `204 No Content`
- generic deserialization
- retry behavior
- error handling

---

## 📄 License

MIT

---

## ⭐ Notes

If you like OkHttp and want a small, predictable HTTP client with a Kotlin DSL, this library is for you.
