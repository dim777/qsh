package tech.ineb.qsh.config

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.security.config.web.server.ServerHttpSecurity
import org.springframework.security.web.server.WebFilterChainProxy
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.web.reactive.function.server.ServerResponse
import org.springframework.web.reactive.function.server.router
import kotlin.test.assertTrue

/**
 * The API-key boundary. Drives the real [SecurityConfig] filter chain through
 * [WebFilterChainProxy] rather than a Spring test slice: no application context, so these
 * run in milliseconds and need no database, while still exercising the actual chain the
 * app builds (Boot 4 also no longer ships @WebFluxTest).
 *
 * Routes here stand in for the real ones — the rule under test is `anyExchange()
 * .authenticated()`, so what matters is that *no* path is reachable without the key.
 *
 * @author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
class ApiKeySecurityTest {

    /** Arbitrary fixed UUID — SecurityConfig rejects anything that isn't a UUID. */
    private val key = "3f2a1c48-9b7e-4d51-8a06-2c5d7e9f1b34"
    private val meta = "/qsh/meta?security=SBER&date=2026-06-23"

    private val client: WebTestClient = run {
        val routes = router {
            GET("/qsh/meta") { ServerResponse.ok().bodyValue(mapOf("ok" to true)) }
            GET("/qsh/quotes") { ServerResponse.ok().bodyValue(mapOf("ok" to true)) }
            POST("/qsh/ingest") { ServerResponse.ok().bodyValue(mapOf("ok" to true)) }
        }
        val chain = SecurityConfig(ApiKeyProperties(key)).securityWebFilterChain(ServerHttpSecurity.http())
        val spec: WebTestClient.RouterFunctionSpec = WebTestClient.bindToRouterFunction(routes)
        spec.webFilter<WebTestClient.RouterFunctionSpec>(WebFilterChainProxy(chain))
        spec.build()
    }

    @Test
    fun `no api key is rejected`() {
        client.get().uri(meta).exchange().expectStatus().isUnauthorized
    }

    @Test
    fun `a wrong but well-formed key is rejected`() {
        client.get().uri(meta)
            .header(SecurityConfig.API_KEY_HEADER, "11111111-1111-1111-1111-111111111111")
            .exchange().expectStatus().isUnauthorized
    }

    @Test
    fun `a blank key is rejected`() {
        client.get().uri(meta).header(SecurityConfig.API_KEY_HEADER, "   ")
            .exchange().expectStatus().isUnauthorized
    }

    /** A prefix must not pass — guards against a truncating or prefix-based comparison. */
    @Test
    fun `a truncated key is rejected`() {
        client.get().uri(meta).header(SecurityConfig.API_KEY_HEADER, key.substring(0, 20))
            .exchange().expectStatus().isUnauthorized
    }

    @Test
    fun `a key with trailing whitespace is rejected`() {
        client.get().uri(meta).header(SecurityConfig.API_KEY_HEADER, "$key ")
            .exchange().expectStatus().isUnauthorized
    }

    /** It's a credential: it must not be accepted from the URL, where it would get logged. */
    @Test
    fun `the key is not accepted as a query parameter`() {
        client.get().uri("$meta&apiKey=$key").exchange().expectStatus().isUnauthorized
    }

    @Test
    fun `writes are protected too, not just reads`() {
        client.post().uri("/qsh/ingest")
            .header("Content-Type", "application/json")
            .bodyValue("""{"date":"2026-06-23","securities":["SBER"]}""")
            .exchange().expectStatus().isUnauthorized
    }

    /** Unknown paths must 401, not 404, so the chain can't be used to probe for routes. */
    @Test
    fun `unknown paths are protected as well`() {
        client.get().uri("/definitely-not-a-route").exchange().expectStatus().isUnauthorized
    }

    @Test
    fun `the correct key is accepted`() {
        client.get().uri(meta).header(SecurityConfig.API_KEY_HEADER, key)
            .exchange().expectStatus().isOk
    }

    /** HTTP header names are case-insensitive; the lookup must not assume the casing. */
    @Test
    fun `the header name is matched case-insensitively`() {
        client.get().uri(meta).header("x-api-key", key).exchange().expectStatus().isOk
    }

    @Test
    fun `a 401 leaks nothing about the expected key`() {
        val body = client.get().uri(meta).exchange()
            .expectStatus().isUnauthorized
            .expectBody().returnResult().responseBody?.toString(Charsets.UTF_8) ?: ""
        assertTrue(!body.contains(key), "401 body must not echo the expected key")
        assertTrue(body.isEmpty(), "401 body should be empty, was: $body")
    }

    // ── fail-closed configuration ─────────────────────────────────────────────────
    // An unset or malformed key must stop the application from starting, rather than
    // leaving it running with an unguessable-but-empty credential.

    @Test
    fun `an unset key refuses to construct`() {
        val ex = assertThrows<IllegalArgumentException> { SecurityConfig(ApiKeyProperties("")) }
        assertTrue(ex.message!!.contains("QSH_API_KEY"), "should name the env var: ${ex.message}")
    }

    @Test
    fun `a blank key refuses to construct`() {
        assertThrows<IllegalArgumentException> { SecurityConfig(ApiKeyProperties("   ")) }
    }

    @Test
    fun `a non-UUID key refuses to construct`() {
        val ex = assertThrows<IllegalArgumentException> { SecurityConfig(ApiKeyProperties("hunter2")) }
        assertTrue(ex.message!!.contains("UUID"), "should say it must be a UUID: ${ex.message}")
    }
}
