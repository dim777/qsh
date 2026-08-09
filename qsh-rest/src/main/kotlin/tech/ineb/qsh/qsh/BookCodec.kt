package tech.ineb.qsh.qsh

import tech.ineb.qsh.reader.Quote

/**
 * Single owner of the stored order-book representation and its inverse.
 *
 * [encode] turns a reader snapshot into the four parallel arrays that `md.qsh_quote`
 * stores; [decode] rebuilds the wire payload from them. They are kept together because
 * they are a round-trip pair: the ordering and sign conventions have to agree, and a
 * silent disagreement would corrupt every served book.
 *
 * Conventions, in one place:
 * - The reader's book is descending by price, with bids as negative volume.
 * - Bids keep reader order (descending price); asks are reversed to ascending price.
 *   So element 0 is the best level on each side.
 * - Signs are dropped: stored quantities are always positive.
 * - Side totals are not stored; [decode] sums them.
 *
 * @author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
object BookCodec {

    fun encode(seq: Int, tsMs: Long, book: List<Quote>): QuoteRow {
        var nBids = 0
        var nAsks = 0
        for (qt in book) if (qt.volume < 0) nBids++ else if (qt.volume > 0) nAsks++

        val bidPrices = IntArray(nBids); val bidQtys = IntArray(nBids)
        val askPrices = IntArray(nAsks); val askQtys = IntArray(nAsks)
        var b = 0
        var a = nAsks - 1   // fill asks back-to-front = reverse to ascending price
        for (qt in book) {
            if (qt.volume < 0) {
                bidPrices[b] = narrow(qt.price, "price"); bidQtys[b] = narrow(-qt.volume, "volume"); b++
            } else if (qt.volume > 0) {
                askPrices[a] = narrow(qt.price, "price"); askQtys[a] = narrow(qt.volume, "volume"); a--
            }
        }
        return QuoteRow(seq, tsMs, bidPrices, bidQtys, askPrices, askQtys)
    }

    fun decode(row: QuoteRow): BookPayload {
        var bidVolume = 0L
        var askVolume = 0L
        val bids = ArrayList<Level>(row.bidPrices.size)
        val asks = ArrayList<Level>(row.askPrices.size)
        for (i in row.bidPrices.indices) {
            bids += Level(row.bidPrices[i], row.bidQtys[i]); bidVolume += row.bidQtys[i]
        }
        for (i in row.askPrices.indices) {
            asks += Level(row.askPrices[i], row.askQtys[i]); askVolume += row.askQtys[i]
        }
        return BookPayload(bids, asks, bidVolume, askVolume)
    }

    /**
     * The reader models prices/volumes as Long, but the book columns are int[] — half the
     * bytes of bigint[] and materially better compression. Observed MOEX values are four
     * to six digits, so int is ample; narrow explicitly so an instrument that ever exceeds
     * it fails the ingest loudly instead of silently wrapping.
     */
    private fun narrow(v: Long, what: String): Int {
        if (v < Int.MIN_VALUE || v > Int.MAX_VALUE) {
            throw ArithmeticException(
                "QSH $what $v exceeds int32 — md.qsh_quote stores the book as int[]; " +
                    "widen those columns to bigint[] if this instrument needs it"
            )
        }
        return v.toInt()
    }
}
