package tech.ineb.qsh.backtest

import tech.ineb.qsh.reader.*
import java.io.Closeable

/**
 * Backtest facade over the QSH reader. Merges a Quotes file and a Deals file into
 * one time-ordered stream of JSON events, one per call to [nextJson], matching the
 * schema consumed by `engine/backtest/qsh_source.py`:
 *
 * ```
 * {"ts": <epoch_ms>, "kind": "quote",
 *  "payload": {"bids":[{"price":..,"quantity":..}], "asks":[...],
 *              "bidVolume":.., "askVolume":..}}
 * {"ts": <epoch_ms>, "kind": "deal",
 *  "payload": {"side":"BUY"|"SELL", "price":.., "quantity":..}}
 * ```
 *
 * Designed to be called from GraalPy via Java interop (see `QSH.md`):
 * ```
 * new QshBacktestReader(quotesPath, dealsPath, ticker, classCode)
 * String nextJson()   // one event, or null at end of stream
 * ```
 *
 * NOTE on prices: QSH stores prices as the exchange's integer representation
 * (points / min-steps), emitted here verbatim as numbers. Any per-instrument
 * scaling to a rouble price is applied downstream (it depends on MINSTEP /
 * STEPPRICE, which live in the strategy's instrument spec).
 */
class QshBacktestReader @JvmOverloads constructor(
    quotesPath: String?,
    dealsPath: String?,
    @Suppress("unused") private val ticker: String = "",
    @Suppress("unused") private val classCode: String = "",
) : Closeable {

    private val quotes: QshReader? = quotesPath?.takeIf { it.isNotBlank() }?.let { QshReader.open(it) }
    private val deals: QshReader? = dealsPath?.takeIf { it.isNotBlank() }?.let { QshReader.open(it) }

    private var pendingQuote: QshRecord? = quotes?.read()
    private var pendingDeal: QshRecord? = deals?.read()

    /** Return the next event as a JSON line, or null once both streams are drained. */
    fun nextJson(): String? {
        val q = pendingQuote
        val d = pendingDeal
        return when {
            q == null && d == null -> null
            d == null || (q != null && q.timeMs <= d.timeMs) -> {
                pendingQuote = quotes?.read()
                quoteJson(q!!)
            }

            else -> {
                pendingDeal = deals?.read()
                dealJson(d)
            }
        }
    }

    override fun close() {
        quotes?.close()
        deals?.close()
    }

    // --- JSON rendering (manual to keep the library dependency-free) ----------

    @Suppress("UNCHECKED_CAST")
    private fun quoteJson(rec: QshRecord): String {
        val book = rec.data as List<Quote>
        // The book snapshot is DESCENDING by price. Bids in that order are already
        // best-first (highest bid first). Asks, however, must be ASCENDING so the
        // consumer's asks[0] is the BEST (lowest) ask — collect and reverse them.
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
                askEntries.add("{\"price\":${qt.price},\"quantity\":${qt.volume}}")
            }
        }
        val asks = askEntries.asReversed().joinToString(",")
        return "{\"ts\":${rec.timeMs},\"kind\":\"quote\",\"payload\":{" +
                "\"bids\":[$bids],\"asks\":[$asks]," +
                "\"bidVolume\":$bidVolume,\"askVolume\":$askVolume}}"
    }

    private fun dealJson(rec: QshRecord): String {
        val deal = rec.data as Deal
        val side = when (deal.type) {
            DealType.BUY -> "BUY"
            DealType.SELL -> "SELL"
            DealType.UNKNOWN -> "UNKNOWN"
        }
        return "{\"ts\":${rec.timeMs},\"kind\":\"deal\",\"payload\":{" +
                "\"side\":\"$side\",\"price\":${deal.price},\"quantity\":${deal.volume}}}"
    }

    companion object {
        /**
         * CLI: convert QSH files to a JSONL event stream for CPython replay.
         *   args: <quotesPath|-> <dealsPath|-> [outPath]
         * Use "-" to skip a stream. Writes to stdout if [outPath] is omitted.
         */
        @JvmStatic
        fun main(args: Array<String>) {
            if (args.size < 2) {
                System.err.println("usage: QshBacktestReader <quotes|-> <deals|-> [out.jsonl]")
                return
            }
            val quotes = args[0].takeUnless { it == "-" }
            val deals = args[1].takeUnless { it == "-" }
            val out = if (args.size >= 3) java.io.PrintWriter(java.io.FileWriter(args[2])) else null
            val sink = out ?: java.io.PrintWriter(System.out)
            QshBacktestReader(quotes, deals).use { r ->
                var line = r.nextJson()
                while (line != null) {
                    sink.println(line)
                    line = r.nextJson()
                }
            }
            sink.flush()
            out?.close()
        }
    }
}
