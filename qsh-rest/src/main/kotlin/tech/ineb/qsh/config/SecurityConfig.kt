package tech.ineb.qsh.config

import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.authentication.ReactiveAuthenticationManager
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.config.web.server.SecurityWebFiltersOrder
import org.springframework.security.config.web.server.ServerHttpSecurity
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.web.server.SecurityWebFilterChain
import org.springframework.security.web.server.authentication.AuthenticationWebFilter
import org.springframework.security.web.server.authentication.HttpStatusServerEntryPoint
import org.springframework.security.web.server.authentication.ServerAuthenticationConverter
import org.springframework.security.web.server.authentication.ServerAuthenticationEntryPointFailureHandler
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository
import reactor.core.publisher.Mono
import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import java.util.UUID

/**
 * Static-API-key protection for every route. Callers present the key in the
 * `X-API-Key` header; anything else gets a bare 401.
 *
 * Stateless by design: no session is created (`NoOpServerSecurityContextRepository`),
 * so every request is authenticated on its own. CSRF is disabled because there is no
 * cookie/session to forge against — the credential is an explicit header.
 *
 * @author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@Configuration
@EnableConfigurationProperties(ApiKeyProperties::class)
class SecurityConfig(properties: ApiKeyProperties) {

    companion object {
        const val API_KEY_HEADER = "X-API-Key"
        private const val API_CLIENT_PRINCIPAL = "api-client"
    }

    /**
     * Validated once at startup so a misconfigured deployment fails fast instead of
     * booting with an empty key (which would make every comparison trivially guessable).
     */
    private val expectedKey: ByteArray = properties.apiKey
        .also { key ->
            require(key.isNotBlank()) {
                "qsh.security.api-key is not set — supply the QSH_API_KEY environment " +
                    "variable (a UUID, e.g. `uuidgen`). Refusing to start without it."
            }
            requireNotNull(runCatching { UUID.fromString(key) }.getOrNull()) {
                "qsh.security.api-key must be a UUID (got a ${key.length}-character value)."
            }
        }
        .toByteArray(UTF_8)

    @Bean
    fun securityWebFilterChain(http: ServerHttpSecurity): SecurityWebFilterChain =
        http
            .csrf { it.disable() }
            .formLogin { it.disable() }
            .httpBasic { it.disable() }
            .logout { it.disable() }
            .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
            // Applies to requests that carry no usable X-API-Key at all.
            .exceptionHandling { it.authenticationEntryPoint(unauthorized) }
            .authorizeExchange { it.anyExchange().authenticated() }
            .addFilterAt(apiKeyAuthenticationFilter(), SecurityWebFiltersOrder.AUTHENTICATION)
            .build()

    private val unauthorized = HttpStatusServerEntryPoint(HttpStatus.UNAUTHORIZED)

    private fun apiKeyAuthenticationFilter() =
        AuthenticationWebFilter(authenticationManager).apply {
            setServerAuthenticationConverter(headerConverter)
            // Applies to requests that carry a *wrong* X-API-Key.
            setAuthenticationFailureHandler(ServerAuthenticationEntryPointFailureHandler(unauthorized))
        }

    /** Lifts the header into an unauthenticated token; absent/blank header → empty (→ 401). */
    private val headerConverter = ServerAuthenticationConverter { exchange ->
        Mono.justOrEmpty(exchange.request.headers.getFirst(API_KEY_HEADER))
            .filter { it.isNotBlank() }
            .map { UsernamePasswordAuthenticationToken(API_CLIENT_PRINCIPAL, it) }
    }

    private val authenticationManager = ReactiveAuthenticationManager { authentication ->
        val presented = authentication.credentials.toString().toByteArray(UTF_8)
        // Constant-time: a length-independent early exit would leak the key byte by byte.
        if (MessageDigest.isEqual(presented, expectedKey)) {
            Mono.just(
                // credentials dropped: no reason to keep the key in the SecurityContext.
                UsernamePasswordAuthenticationToken(
                    API_CLIENT_PRINCIPAL,
                    null,
                    listOf(SimpleGrantedAuthority("ROLE_API"))
                )
            )
        } else {
            // Deliberately not logged: the rejected value is a credential.
            Mono.error(BadCredentialsException("Invalid API key"))
        }
    }
}
