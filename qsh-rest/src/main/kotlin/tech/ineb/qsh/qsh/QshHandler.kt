package tech.ineb.qsh.qsh

import tools.jackson.databind.ObjectMapper
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.server.ServerRequest
import org.springframework.web.reactive.function.server.ServerResponse
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers
import java.time.LocalDate

/**
 * HTTP handlers for QSH ingestion + paginated reads. Blocking work (downloads,
 * parsing, JDBC) is offloaded to [Schedulers.boundedElastic] so the reactive
 * event loop stays free. Read payloads match the Python backtester's MarketEvent
 * shapes so the consumer maps 1:1.
 */
@Component
class QshHandler(
    private val ingestService: QshIngestService,
    private val repo: QshRepository,
    private val mapper: ObjectMapper,
) {
    fun ingest(request: ServerRequest): Mono<ServerResponse> =
        request.bodyToMono(IngestRequest::class.java).flatMap { req ->
            Mono.fromCallable { ingestService.ingest(req) }
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap { ServerResponse.ok().contentType(APPLICATION_JSON).bodyValue(it) }
        }

    fun meta(request: ServerRequest): Mono<ServerResponse> {
        val security = request.reqParam("security")
        val date = LocalDate.parse(request.reqParam("date"))
        val stream = request.queryParam("stream").orElse("quotes").lowercase()
        return Mono.fromCallable {
            val m = when (stream) {
                "quotes" -> repo.metaQuotes(security, date)
                "deals" -> repo.metaDeals(security, date)
                "auxinfo" -> repo.metaAux(security, date)
                else -> throw IllegalArgumentException("unknown stream '$stream'")
            }
            MetaResponse(security, date.toString(), stream, m.count, m.minTsMs, m.maxTsMs)
        }.subscribeOn(Schedulers.boundedElastic())
            .flatMap { ServerResponse.ok().contentType(APPLICATION_JSON).bodyValue(it) }
    }

    fun quotes(request: ServerRequest): Mono<ServerResponse> = page(request) { sec, date, offset, size ->
        repo.pageQuotes(sec, date, offset, size).map { PageItem(it.tsMs, mapper.readTree(it.book)) }
    }

    fun deals(request: ServerRequest): Mono<ServerResponse> = page(request) { sec, date, offset, size ->
        repo.pageDeals(sec, date, offset, size).map { PageItem(it.tsMs, DealPayload(it.side, it.price, it.volume)) }
    }

    fun auxinfo(request: ServerRequest): Mono<ServerResponse> = page(request) { sec, date, offset, size ->
        repo.pageAux(sec, date, offset, size).map {
            PageItem(it.tsMs, AuxPayload(it.price, it.askTotal, it.bidTotal, it.openInterest,
                it.hiLimit, it.loLimit, it.deposit, it.rate, it.message))
        }
    }

    private fun page(
        request: ServerRequest,
        fetch: (String, LocalDate, Int, Int) -> List<PageItem>,
    ): Mono<ServerResponse> {
        val security = request.reqParam("security")
        val date = LocalDate.parse(request.reqParam("date"))
        val pageNum = request.queryParam("page").map { it.toInt() }.orElse(0)
        val size = request.queryParam("size").map { it.toInt() }.orElse(5000)
        return Mono.fromCallable {
            val items = fetch(security, date, pageNum * size, size)
            PageResponse(pageNum, size, items.size, items)
        }.subscribeOn(Schedulers.boundedElastic())
            .flatMap { ServerResponse.ok().contentType(APPLICATION_JSON).bodyValue(it) }
    }

    private fun ServerRequest.reqParam(name: String): String =
        queryParam(name).orElseThrow { IllegalArgumentException("missing required query param '$name'") }
}
