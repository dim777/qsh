package tech.ineb.qsh.qsh

/** POST /qsh/ingest request. `streams` defaults to all three when null. */
data class IngestRequest(
    val date: String = "",
    val securities: List<String> = emptyList(),
    val streams: List<String>? = null,
)

data class IngestResult(val security: String, val stream: String, val rows: Int, val status: String)
data class IngestResponse(val date: String, val results: List<IngestResult>)

/** GET /qsh/meta response. */
data class MetaResponse(
    val security: String, val date: String, val stream: String,
    val count: Long, val minTsMs: Long?, val maxTsMs: Long?,
)

/**
 * One paginated event. `payload` is shaped to match the Python backtester's
 * MarketEvent payloads: for quotes it's the raw book object
 * ({"bids","asks","bidVolume","askVolume"}); for deals/aux a typed object below.
 */
data class PageItem(val tsMs: Long, val payload: Any)
data class PageResponse(val page: Int, val size: Int, val count: Int, val items: List<PageItem>)

data class DealPayload(val side: String, val price: Long, val quantity: Long)
data class AuxPayload(
    val price: Long, val askTotal: Long, val bidTotal: Long, val openInterest: Long,
    val hiLimit: Long, val loLimit: Long, val deposit: Double, val rate: Double, val message: String,
)
