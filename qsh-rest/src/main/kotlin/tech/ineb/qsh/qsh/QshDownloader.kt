package tech.ineb.qsh.qsh

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration

/**
 * Downloads a single QSH day file from the public QScalp mirror to a temp file.
 *
 * The mirror lays files out as `<baseUrl>/<date>/<TICKER>.<date>.<Stream>.qsh`
 * (Stream ∈ {Quotes, Deals, AuxInfo}); the bytes are gzip-compressed QSH v4 —
 * we download them verbatim and let qsh-lib's `QshReader` decompress.
 *
 * This is a BLOCKING call (java.net.http). Ingestion runs it on a bounded-elastic
 * scheduler, so streaming to a file (not into memory) keeps footprint flat
 * regardless of file size.
 */
@Component
class QshDownloader(
    @Value("\${qsh.mirror.base-url:https://erinrv.qscalp.ru}") private val baseUrl: String,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(30))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()

    /** Download the (security, date, stream) file; null if the mirror has no such file (404). */
    fun download(security: String, date: String, stream: String): Path? {
        val url = "$baseUrl/$date/$security.$date.$stream.qsh"
        val tmp = Files.createTempFile("qsh-$security-$stream-", ".qsh")
        val req = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofMinutes(10))
            .header("User-Agent", "qsh-rest/1.0")
            .GET().build()
        log.info("downloading {}", url)
        val resp = http.send(req, HttpResponse.BodyHandlers.ofFile(tmp))
        if (resp.statusCode() != 200) {
            Files.deleteIfExists(tmp)
            log.warn("mirror returned HTTP {} for {} — treating as missing", resp.statusCode(), url)
            return null
        }
        return tmp
    }
}
