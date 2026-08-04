package tech.ineb.qsh.qsh

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tech.ineb.qsh.reader.AuxInfo
import tech.ineb.qsh.reader.Deal
import tech.ineb.qsh.reader.Quote
import tech.ineb.qsh.reader.QshReader
import tech.ineb.qsh.reader.StreamType
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate

/**
 * Downloads a day's QSH files for named securities, parses them with the qsh-lib
 * reader, and persists rows via [QshRepository]. Delete-then-insert per (security,
 * stream) makes re-ingestion idempotent; rows are flushed in [BATCH]-sized
 * multi-row inserts so memory stays flat over a ~200k-record file.
 *
 * All methods are BLOCKING (network + JDBC) — the handler runs them on a
 * bounded-elastic scheduler, off the Netty event loop.
 */
@Service
class QshIngestService(
    private val downloader: QshDownloader,
    private val repo: QshRepository,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun ingest(req: IngestRequest): IngestResponse {
        val streams = req.streams ?: DEFAULT_STREAMS
        val results = ArrayList<IngestResult>()
        for (security in req.securities) {
            for (stream in streams) {
                results += runCatching { ingestStream(security, req.date, stream) }
                    .getOrElse {
                        log.error("ingest {} {} {} failed", security, req.date, stream, it)
                        IngestResult(security, stream, 0, "error: ${it.message}")
                    }
            }
        }
        return IngestResponse(req.date, results)
    }

    private fun ingestStream(security: String, date: String, stream: String): IngestResult {
        val localDate = LocalDate.parse(date)
        val path = downloader.download(security, date, stream)
            ?: return IngestResult(security, stream, 0, "missing")
        try {
            val rows = when (stream) {
                "Quotes" -> ingestQuotes(security, localDate, path)
                "Deals" -> ingestDeals(security, localDate, path)
                "AuxInfo" -> ingestAux(security, localDate, path)
                else -> return IngestResult(security, stream, 0, "unsupported stream")
            }
            log.info("ingested {} {} {} — {} rows", security, date, stream, rows)
            return IngestResult(security, stream, rows, "ok")
        } finally {
            Files.deleteIfExists(path)
        }
    }

    private fun ingestQuotes(security: String, date: LocalDate, path: Path): Int {
        repo.deleteQuotes(security, date)
        var seq = 0; var total = 0
        val batch = ArrayList<QuoteRow>(BATCH)
        QshReader.open(path).use { reader ->
            while (true) {
                val rec = reader.read() ?: break
                if (rec.type == StreamType.QUOTES) {
                    @Suppress("UNCHECKED_CAST")
                    batch += QuoteRow(seq, rec.timeMs, bookJson(rec.data as List<Quote>))
                }
                seq++
                if (batch.size >= BATCH) { repo.insertQuotes(security, date, batch); total += batch.size; batch.clear() }
            }
        }
        if (batch.isNotEmpty()) { repo.insertQuotes(security, date, batch); total += batch.size }
        return total
    }

    private fun ingestDeals(security: String, date: LocalDate, path: Path): Int {
        repo.deleteDeals(security, date)
        var seq = 0; var total = 0
        val batch = ArrayList<DealRow>(BATCH)
        QshReader.open(path).use { reader ->
            while (true) {
                val rec = reader.read() ?: break
                if (rec.type == StreamType.DEALS) {
                    val d = rec.data as Deal
                    batch += DealRow(seq, rec.timeMs, d.id, d.type.name, d.price, d.volume, d.openInterest)
                }
                seq++
                if (batch.size >= BATCH) { repo.insertDeals(security, date, batch); total += batch.size; batch.clear() }
            }
        }
        if (batch.isNotEmpty()) { repo.insertDeals(security, date, batch); total += batch.size }
        return total
    }

    private fun ingestAux(security: String, date: LocalDate, path: Path): Int {
        repo.deleteAux(security, date)
        var seq = 0; var total = 0
        val batch = ArrayList<AuxRow>(BATCH)
        QshReader.open(path).use { reader ->
            while (true) {
                val rec = reader.read() ?: break
                if (rec.type == StreamType.AUX_INFO) {
                    val a = rec.data as AuxInfo
                    batch += AuxRow(seq, rec.timeMs, a.price, a.askTotal, a.bidTotal, a.openInterest,
                        a.hiLimit, a.loLimit, a.deposit, a.rate, a.message)
                }
                seq++
                if (batch.size >= BATCH) { repo.insertAux(security, date, batch); total += batch.size; batch.clear() }
            }
        }
        if (batch.isNotEmpty()) { repo.insertAux(security, date, batch); total += batch.size }
        return total
    }

    /**
     * Shape a QSH book snapshot into the wire/stored JSON. The reader's book is
     * descending by price: bids (volume<0) stay best-first; asks (volume>0) are
     * reversed to ascending so asks[0] is the best (lowest) ask. Signs dropped,
     * side totals summed. This matches the Python backtester's quote payload.
     */
    private fun bookJson(book: List<Quote>): String {
        val bids = StringBuilder()
        val askEntries = ArrayList<String>()
        var bidVolume = 0L
        var askVolume = 0L
        for (qt in book) {
            if (qt.volume < 0) {
                val v = -qt.volume
                bidVolume += v
                if (bids.isNotEmpty()) bids.append(',')
                bids.append("{\"price\":").append(qt.price).append(",\"quantity\":").append(v).append('}')
            } else if (qt.volume > 0) {
                askVolume += qt.volume
                askEntries += "{\"price\":${qt.price},\"quantity\":${qt.volume}}"
            }
        }
        val asks = askEntries.asReversed().joinToString(",")
        return "{\"bids\":[$bids],\"asks\":[$asks],\"bidVolume\":$bidVolume,\"askVolume\":$askVolume}"
    }

    companion object {
        private const val BATCH = 5000
        private val DEFAULT_STREAMS = listOf("Quotes", "Deals", "AuxInfo")
    }
}
