package tech.ineb.qsh.reader

import java.util.TreeMap

/**
 * QSH v4 per-stream decoders, ported from `Reader/V4/{QuotesStream,DealsStream,
 * AuxInfoStream}.cs`. Each stream owns the mutable "last value" state that the
 * delta encodings are relative to, so a single instance must be driven in record
 * order for the lifetime of the file.
 */
internal sealed class QshStream(val type: StreamType) {
    /** Instrument this stream carries, read from the per-stream header. */
    var security: String = ""
        protected set

    /** Consume one record body and return its parsed payload. */
    abstract fun read(r: ByteReader, recordMs: Long): Any
}

/**
 * Quotes (order book). QScalp keeps a sparse price→volume map that is *diffed*
 * per record: within a record a running price accumulates signed deltas, and a
 * volume of 0 removes that level. Positive volume = ask, negative = bid. Each
 * read returns a full snapshot of the current book with best-bid/ask tagged.
 */
internal class QuotesStream(header: ByteReader) : QshStream(StreamType.QUOTES) {
    // TreeMap sorted DESCENDING by price (QScalp `RawQuotes` ordering).
    private val book = TreeMap<Long, Long>(reverseOrder())
    private var lastPrice = 0L

    init {
        security = header.readString()
    }

    override fun read(r: ByteReader, recordMs: Long): List<Quote> {
        val count = r.readLeb128()
        var i = 0L
        while (i < count) {
            lastPrice += r.readLeb128()
            val volume = r.readLeb128()
            if (volume == 0L) {
                book.remove(lastPrice)
            } else {
                book[lastPrice] = volume
            }
            i++
        }
        return snapshot()
    }

    /**
     * Materialize the book. Walking descending price, volumes stay positive
     * (asks) until they flip negative (bids); the boundary levels are the best
     * ask (last ask) and best bid (first bid), matching `RawQuotes.GetQuotes`.
     */
    private fun snapshot(): List<Quote> {
        val out = ArrayList<Quote>(book.size)
        var prevWasAsk = false
        var bestAskIdx = -1
        for ((price, vol) in book) {
            val isAsk = vol > 0
            if (isAsk) bestAskIdx = out.size
            val type = if (isAsk) QuoteType.ASK else QuoteType.BID
            out.add(Quote(price, vol, type))
            // first bid after the asks = best bid
            if (!isAsk && prevWasAsk) {
                out[out.size - 1] = out[out.size - 1].copy(type = QuoteType.BEST_BID)
            }
            prevWasAsk = isAsk
        }
        if (bestAskIdx >= 0) {
            out[bestAskIdx] = out[bestAskIdx].copy(type = QuoteType.BEST_ASK)
        }
        return out
    }
}

/**
 * Deals (trades). QScalp `DealsStream`: a flags byte selects which fields are
 * present; growing fields (DateTime, Id) use the growing codec, the rest are
 * signed-LEB deltas, and the low two flag bits carry the [DealType].
 */
internal class DealsStream(header: ByteReader) : QshStream(StreamType.DEALS) {
    private var lastMs = 0L
    private var id = 0L
    private var orderId = 0L
    private var price = 0L
    private var volume = 0L
    private var oi = 0L

    init {
        security = header.readString()
    }

    override fun read(r: ByteReader, recordMs: Long): Deal {
        val flags = r.readUByte()
        val type = DealType.from(flags and DealFlags.TYPE)
        if (flags and DealFlags.DATE_TIME != 0) lastMs = r.readGrowing(lastMs)
        if (flags and DealFlags.ID != 0) id = r.readGrowing(id)
        if (flags and DealFlags.ORDER_ID != 0) orderId += r.readLeb128()
        if (flags and DealFlags.PRICE != 0) price += r.readLeb128()
        if (flags and DealFlags.VOLUME != 0) volume = r.readLeb128()
        if (flags and DealFlags.OI != 0) oi += r.readLeb128()
        return Deal(lastMs, id, orderId, type, price, volume, oi)
    }
}

/**
 * AuxInfo (session info). QScalp `AuxInfoStream`: a flags byte gates each field;
 * SessionInfo carries hi/lo price limits plus the margin deposit (a double), and
 * Rate/Message are a double/string respectively.
 */
internal class AuxInfoStream(header: ByteReader) : QshStream(StreamType.AUX_INFO) {
    private var lastMs = 0L
    private var askTotal = 0L
    private var bidTotal = 0L
    private var oi = 0L
    private var price = 0L
    private var hiLimit = 0L
    private var loLimit = 0L
    private var deposit = 0.0
    private var rate = 0.0

    init {
        security = header.readString()
    }

    override fun read(r: ByteReader, recordMs: Long): AuxInfo {
        val flags = r.readUByte()
        if (flags and AuxInfoFlags.DATE_TIME != 0) lastMs = r.readGrowing(lastMs)
        if (flags and AuxInfoFlags.ASK_TOTAL != 0) askTotal += r.readLeb128()
        if (flags and AuxInfoFlags.BID_TOTAL != 0) bidTotal += r.readLeb128()
        if (flags and AuxInfoFlags.OI != 0) oi += r.readLeb128()
        if (flags and AuxInfoFlags.PRICE != 0) price += r.readLeb128()
        if (flags and AuxInfoFlags.SESSION_INFO != 0) {
            hiLimit = r.readLeb128()
            loLimit = r.readLeb128()
            deposit = r.readDouble()
        }
        if (flags and AuxInfoFlags.RATE != 0) rate = r.readDouble()
        var message = ""
        if (flags and AuxInfoFlags.MESSAGE != 0) message = r.readString()
        return AuxInfo(lastMs, price, askTotal, bidTotal, oi, hiLimit, loLimit, deposit, rate, message)
    }
}
