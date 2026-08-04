package tech.ineb.qsh.config

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * The single static API key that guards every endpoint, supplied via the
 * `QSH_API_KEY` environment variable (see `application.yml`).
 *
 * @author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@ConfigurationProperties(prefix = "qsh.security")
data class ApiKeyProperties(
    /** Expected value of the `X-API-Key` header. A UUID; required — startup fails if unset. */
    val apiKey: String = ""
)
