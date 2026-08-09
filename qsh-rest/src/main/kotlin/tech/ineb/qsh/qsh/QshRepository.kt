package tech.ineb.qsh.qsh

import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import tech.ineb.qsh.entities.Tables.QSH_AUXINFO
import tech.ineb.qsh.entities.Tables.QSH_DEAL
import tech.ineb.qsh.entities.Tables.QSH_QUOTE
import java.time.LocalDate

/**
 * One order-book snapshot, held as four index-aligned arrays exactly as stored:
 * `bidPrices[i]` pairs with `bidQtys[i]`, element 0 is the best level on each side
 * (bids descending by price, asks ascending). Quantities are positive.
 */
data class QuoteRow(
    val seq: Int, val tsMs: Long,
    val bidPrices: IntArray, val bidQtys: IntArray,
    val askPrices: IntArray, val askQtys: IntArray,
) {
    // A data class holding arrays would otherwise compare them by reference, so two rows
    // with identical books would be unequal. Compare contents instead.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is QuoteRow) return false
        return seq == other.seq && tsMs == other.tsMs &&
            bidPrices.contentEquals(other.bidPrices) && bidQtys.contentEquals(other.bidQtys) &&
            askPrices.contentEquals(other.askPrices) && askQtys.contentEquals(other.askQtys)
    }

    override fun hashCode(): Int {
        var h = seq
        h = 31 * h + tsMs.hashCode()
        h = 31 * h + bidPrices.contentHashCode()
        h = 31 * h + bidQtys.contentHashCode()
        h = 31 * h + askPrices.contentHashCode()
        h = 31 * h + askQtys.contentHashCode()
        return h
    }

    override fun toString(): String =
        "QuoteRow(seq=$seq, tsMs=$tsMs, bids=${bidPrices.toList().zip(bidQtys.toList())}, " +
            "asks=${askPrices.toList().zip(askQtys.toList())})"
}
data class DealRow(
    val seq: Int, val tsMs: Long, val dealId: Long, val side: String,
    val price: Long, val volume: Long, val openInterest: Long
)

data class AuxRow(
    val seq: Int, val tsMs: Long, val price: Long, val askTotal: Long,
    val bidTotal: Long, val openInterest: Long, val hiLimit: Long, val loLimit: Long,
    val deposit: Double, val rate: Double, val message: String
)

/** count + min/max ts for a (security, date, stream). */
data class StreamMeta(val count: Long, val minTsMs: Long?, val maxTsMs: Long?)

/**
 * jOOQ access for the raw QSH tables. Inserts are multi-row (one statement per
 * flushed batch); reads are OFFSET-paginated and ORDER BY (ts_ms, seq) so page
 * boundaries are stable despite non-unique timestamps.
 */
@Repository
class QshRepository(private val dsl: DSLContext) {

    // ── ingest (delete-then-insert = idempotent re-ingest) ────────────────────

    fun deleteDay(security: String, date: LocalDate) {
        dsl.deleteFrom(QSH_QUOTE).where(QSH_QUOTE.SECURITY.eq(security)).and(QSH_QUOTE.TRADE_DATE.eq(date)).execute()
        dsl.deleteFrom(QSH_DEAL).where(QSH_DEAL.SECURITY.eq(security)).and(QSH_DEAL.TRADE_DATE.eq(date)).execute()
        dsl.deleteFrom(QSH_AUXINFO).where(QSH_AUXINFO.SECURITY.eq(security)).and(QSH_AUXINFO.TRADE_DATE.eq(date))
            .execute()
    }

    fun deleteQuotes(security: String, date: LocalDate) =
        dsl.deleteFrom(QSH_QUOTE).where(QSH_QUOTE.SECURITY.eq(security)).and(QSH_QUOTE.TRADE_DATE.eq(date)).execute()

    fun deleteDeals(security: String, date: LocalDate) =
        dsl.deleteFrom(QSH_DEAL).where(QSH_DEAL.SECURITY.eq(security)).and(QSH_DEAL.TRADE_DATE.eq(date)).execute()

    fun deleteAux(security: String, date: LocalDate) =
        dsl.deleteFrom(QSH_AUXINFO).where(QSH_AUXINFO.SECURITY.eq(security)).and(QSH_AUXINFO.TRADE_DATE.eq(date))
            .execute()

    fun insertQuotes(security: String, date: LocalDate, rows: List<QuoteRow>) {
        if (rows.isEmpty()) return
        var step = dsl.insertInto(
            QSH_QUOTE,
            QSH_QUOTE.SECURITY, QSH_QUOTE.TRADE_DATE, QSH_QUOTE.SEQ, QSH_QUOTE.TS_MS,
            QSH_QUOTE.BID_PRICES, QSH_QUOTE.BID_QTYS, QSH_QUOTE.ASK_PRICES, QSH_QUOTE.ASK_QTYS
        ).values(
            security, date, rows[0].seq, rows[0].tsMs,
            rows[0].bidPrices.boxed(), rows[0].bidQtys.boxed(),
            rows[0].askPrices.boxed(), rows[0].askQtys.boxed()
        )
        for (i in 1 until rows.size) {
            val r = rows[i]
            step = step.values(
                security, date, r.seq, r.tsMs,
                r.bidPrices.boxed(), r.bidQtys.boxed(), r.askPrices.boxed(), r.askQtys.boxed()
            )
        }
        step.execute()
    }

    fun insertDeals(security: String, date: LocalDate, rows: List<DealRow>) {
        if (rows.isEmpty()) return
        var step = dsl.insertInto(
            QSH_DEAL,
            QSH_DEAL.SECURITY, QSH_DEAL.TRADE_DATE, QSH_DEAL.SEQ, QSH_DEAL.TS_MS, QSH_DEAL.DEAL_ID,
            QSH_DEAL.SIDE, QSH_DEAL.PRICE, QSH_DEAL.VOLUME, QSH_DEAL.OPEN_INTEREST
        )
            .values(
                security, date, rows[0].seq, rows[0].tsMs, rows[0].dealId,
                rows[0].side, rows[0].price, rows[0].volume, rows[0].openInterest
            )
        for (i in 1 until rows.size) {
            val r = rows[i]
            step = step.values(security, date, r.seq, r.tsMs, r.dealId, r.side, r.price, r.volume, r.openInterest)
        }
        step.execute()
    }

    fun insertAux(security: String, date: LocalDate, rows: List<AuxRow>) {
        if (rows.isEmpty()) return
        var step = dsl.insertInto(
            QSH_AUXINFO,
            QSH_AUXINFO.SECURITY, QSH_AUXINFO.TRADE_DATE, QSH_AUXINFO.SEQ, QSH_AUXINFO.TS_MS, QSH_AUXINFO.PRICE,
            QSH_AUXINFO.ASK_TOTAL, QSH_AUXINFO.BID_TOTAL, QSH_AUXINFO.OPEN_INTEREST, QSH_AUXINFO.HI_LIMIT,
            QSH_AUXINFO.LO_LIMIT, QSH_AUXINFO.DEPOSIT, QSH_AUXINFO.RATE, QSH_AUXINFO.MESSAGE
        )
            .values(
                security, date, rows[0].seq, rows[0].tsMs, rows[0].price, rows[0].askTotal, rows[0].bidTotal,
                rows[0].openInterest, rows[0].hiLimit, rows[0].loLimit, rows[0].deposit, rows[0].rate, rows[0].message
            )
        for (i in 1 until rows.size) {
            val r = rows[i]
            step = step.values(
                security, date, r.seq, r.tsMs, r.price, r.askTotal, r.bidTotal,
                r.openInterest, r.hiLimit, r.loLimit, r.deposit, r.rate, r.message
            )
        }
        step.execute()
    }

    // ── read (paginated) ──────────────────────────────────────────────────────

    // ORDER BY seq, not (ts_ms, seq): QSH writes records in time order, so ts_ms is
    // monotonically non-decreasing in seq and the two orderings are equivalent — but
    // only `seq` is a primary-key prefix, so this sorts for free instead of needing a
    // dedicated (…, ts_ms, seq) index. seq is also the true replay order.
    fun pageQuotes(security: String, date: LocalDate, offset: Int, limit: Int): List<QuoteRow> =
        dsl.select(
            QSH_QUOTE.SEQ, QSH_QUOTE.TS_MS,
            QSH_QUOTE.BID_PRICES, QSH_QUOTE.BID_QTYS, QSH_QUOTE.ASK_PRICES, QSH_QUOTE.ASK_QTYS
        ).from(QSH_QUOTE)
            .where(QSH_QUOTE.SECURITY.eq(security)).and(QSH_QUOTE.TRADE_DATE.eq(date))
            .orderBy(QSH_QUOTE.SEQ).limit(limit).offset(offset)
            .fetch {
                QuoteRow(
                    it[QSH_QUOTE.SEQ], it[QSH_QUOTE.TS_MS],
                    it[QSH_QUOTE.BID_PRICES].unboxed(), it[QSH_QUOTE.BID_QTYS].unboxed(),
                    it[QSH_QUOTE.ASK_PRICES].unboxed(), it[QSH_QUOTE.ASK_QTYS].unboxed()
                )
            }

    fun pageDeals(security: String, date: LocalDate, offset: Int, limit: Int): List<DealRow> =
        dsl.selectFrom(QSH_DEAL)
            .where(QSH_DEAL.SECURITY.eq(security)).and(QSH_DEAL.TRADE_DATE.eq(date))
            .orderBy(QSH_DEAL.SEQ).limit(limit).offset(offset)
            .fetch { DealRow(it.seq, it.tsMs, it.dealId, it.side, it.price, it.volume, it.openInterest) }

    fun pageAux(security: String, date: LocalDate, offset: Int, limit: Int): List<AuxRow> =
        dsl.selectFrom(QSH_AUXINFO)
            .where(QSH_AUXINFO.SECURITY.eq(security)).and(QSH_AUXINFO.TRADE_DATE.eq(date))
            .orderBy(QSH_AUXINFO.SEQ).limit(limit).offset(offset)
            .fetch {
                AuxRow(
                    it.seq, it.tsMs, it.price, it.askTotal, it.bidTotal, it.openInterest,
                    it.hiLimit, it.loLimit, it.deposit, it.rate, it.message
                )
            }

    // ── meta ──────────────────────────────────────────────────────────────────

    fun metaQuotes(security: String, date: LocalDate) =
        meta(QSH_QUOTE.SECURITY, QSH_QUOTE.TRADE_DATE, QSH_QUOTE.TS_MS, security, date)

    fun metaDeals(security: String, date: LocalDate) =
        meta(QSH_DEAL.SECURITY, QSH_DEAL.TRADE_DATE, QSH_DEAL.TS_MS, security, date)

    fun metaAux(security: String, date: LocalDate) =
        meta(QSH_AUXINFO.SECURITY, QSH_AUXINFO.TRADE_DATE, QSH_AUXINFO.TS_MS, security, date)

    private fun meta(
        sec: org.jooq.TableField<*, String>, day: org.jooq.TableField<*, LocalDate>,
        ts: org.jooq.TableField<*, Long>, security: String, date: LocalDate
    ): StreamMeta {
        val r = dsl.select(DSL.count(), DSL.min(ts), DSL.max(ts))
            .from(sec.table)
            .where(sec.eq(security)).and(day.eq(date))
            .fetchOne()!!
        return StreamMeta(r.value1().toLong(), r.value2(), r.value3())
    }
}

// jOOQ maps Postgres int[] to a boxed Integer[]; QuoteRow carries primitive IntArray so
// a full day of books (~232k snapshots x ~40 levels) does not allocate 9M Integer objects.
private fun IntArray.boxed(): Array<Int> = Array(size) { this[it] }

private fun Array<Int>?.unboxed(): IntArray =
    if (this == null) IntArray(0) else IntArray(size) { this[it] }
