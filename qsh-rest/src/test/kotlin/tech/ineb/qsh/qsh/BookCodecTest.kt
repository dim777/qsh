package tech.ineb.qsh.qsh

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tech.ineb.qsh.reader.Quote
import tech.ineb.qsh.reader.QuoteType
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Guards the stored order-book representation. These are the invariants the endpoint
 * contract rests on — bids best-first, asks reversed to ascending, signs dropped, volumes
 * derived — and every one of them is the kind that regresses silently, because a wrong
 * book still serialises to perfectly valid JSON.
 *
 * @author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
class BookCodecTest {

    /** Reader convention: descending by price, bids negative volume, asks positive. */
    private fun bid(price: Long, qty: Long) = Quote(price, -qty, QuoteType.BID)
    private fun ask(price: Long, qty: Long) = Quote(price, qty, QuoteType.ASK)

    /** A realistic snapshot: asks above the spread first (descending), then bids. */
    private fun sampleBook() = listOf(
        ask(30204, 3), ask(30199, 20), ask(30193, 11683),   // descending, as the reader emits
        bid(30192, 3), bid(30191, 5), bid(30188, 4),
    )

    @Test
    fun `bids keep descending price order, best bid first`() {
        val row = BookCodec.encode(0, 1L, sampleBook())
        assertContentEquals(intArrayOf(30192, 30191, 30188), row.bidPrices)
        assertContentEquals(intArrayOf(3, 5, 4), row.bidQtys)
    }

    @Test
    fun `asks are reversed to ascending price, best (lowest) ask first`() {
        val row = BookCodec.encode(0, 1L, sampleBook())
        assertContentEquals(intArrayOf(30193, 30199, 30204), row.askPrices)
        // quantities must be reversed in lockstep with the prices, not independently
        assertContentEquals(intArrayOf(11683, 20, 3), row.askQtys)
    }

    @Test
    fun `bid signs are dropped so stored quantities are positive`() {
        val row = BookCodec.encode(0, 1L, sampleBook())
        assertTrue(row.bidQtys.all { it > 0 }, "stored bid quantities must be positive")
    }

    @Test
    fun `zero-volume levels are dropped from both sides`() {
        val row = BookCodec.encode(0, 1L, listOf(
            ask(30200, 5), Quote(30195, 0, QuoteType.ASK), bid(30190, 7),
        ))
        assertContentEquals(intArrayOf(30200), row.askPrices)
        assertContentEquals(intArrayOf(30190), row.bidPrices)
    }

    @Test
    fun `seq and timestamp are carried through untouched`() {
        val row = BookCodec.encode(4242, 1782187184037L, sampleBook())
        assertEquals(4242, row.seq)
        assertEquals(1782187184037L, row.tsMs)
    }

    @Test
    fun `decode derives side volumes as exact sums`() {
        val payload = BookCodec.decode(BookCodec.encode(0, 1L, sampleBook()))
        assertEquals(3L + 5 + 4, payload.bidVolume)
        assertEquals(11683L + 20 + 3, payload.askVolume)
        assertEquals(payload.bids.sumOf { it.quantity.toLong() }, payload.bidVolume)
        assertEquals(payload.asks.sumOf { it.quantity.toLong() }, payload.askVolume)
    }

    @Test
    fun `decode preserves price-quantity pairing and ordering`() {
        val payload = BookCodec.decode(BookCodec.encode(0, 1L, sampleBook()))
        assertEquals(listOf(Level(30192, 3), Level(30191, 5), Level(30188, 4)), payload.bids)
        assertEquals(listOf(Level(30193, 11683), Level(30199, 20), Level(30204, 3)), payload.asks)
        assertEquals(payload.bids.map { it.price }.sortedDescending(), payload.bids.map { it.price })
        assertEquals(payload.asks.map { it.price }.sorted(), payload.asks.map { it.price })
    }

    @Test
    fun `an empty book yields empty sides rather than nulls`() {
        val payload = BookCodec.decode(BookCodec.encode(0, 1L, emptyList()))
        assertEquals(emptyList(), payload.bids)
        assertEquals(emptyList(), payload.asks)
        assertEquals(0L, payload.bidVolume)
        assertEquals(0L, payload.askVolume)
    }

    @Test
    fun `a one-sided book is handled (real snapshots have these)`() {
        val bidsOnly = BookCodec.decode(BookCodec.encode(0, 1L, listOf(bid(30190, 7))))
        assertEquals(listOf(Level(30190, 7)), bidsOnly.bids)
        assertEquals(emptyList(), bidsOnly.asks)
        assertEquals(0L, bidsOnly.askVolume)

        val asksOnly = BookCodec.decode(BookCodec.encode(0, 1L, listOf(ask(30200, 9))))
        assertEquals(emptyList(), asksOnly.bids)
        assertEquals(listOf(Level(30200, 9)), asksOnly.asks)
        assertEquals(0L, asksOnly.bidVolume)
    }

    /**
     * The property that matters: whatever the reader hands us survives encode→decode with
     * prices/quantities intact and each side correctly sorted. Randomised so it explores
     * shapes the hand-written cases above don't.
     */
    @Test
    fun `encode-decode round-trips arbitrary books`() {
        val rnd = Random(20260623)
        repeat(500) {
            val nBids = rnd.nextInt(0, 25)
            val nAsks = rnd.nextInt(0, 25)
            // reader order: asks descending first, then bids descending
            val askPrices = List(nAsks) { rnd.nextInt(30_000, 31_000).toLong() }.distinct().sortedDescending()
            val bidPrices = List(nBids) { rnd.nextInt(29_000, 30_000).toLong() }.distinct().sortedDescending()
            val asks = askPrices.map { ask(it, rnd.nextInt(1, 500_000).toLong()) }
            val bids = bidPrices.map { bid(it, rnd.nextInt(1, 500_000).toLong()) }

            val payload = BookCodec.decode(BookCodec.encode(0, 1L, asks + bids))

            assertEquals(bidPrices, payload.bids.map { it.price.toLong() })
            assertEquals(askPrices.sorted(), payload.asks.map { it.price.toLong() })
            assertEquals(bids.sumOf { -it.volume }, payload.bidVolume)
            assertEquals(asks.sumOf { it.volume }, payload.askVolume)
            // pairing preserved: each returned level matches the source quote for that price
            val srcAsk = asks.associate { it.price to it.volume }
            payload.asks.forEach { assertEquals(srcAsk[it.price.toLong()], it.quantity.toLong()) }
        }
    }

    @Test
    fun `a price beyond int32 fails loudly instead of silently wrapping`() {
        val ex = assertThrows<ArithmeticException> {
            BookCodec.encode(0, 1L, listOf(ask(Int.MAX_VALUE + 1L, 5)))
        }
        assertTrue(ex.message!!.contains("bigint[]"), "should say how to fix it: ${ex.message}")
    }

    @Test
    fun `a quantity beyond int32 fails loudly instead of silently wrapping`() {
        assertThrows<ArithmeticException> {
            BookCodec.encode(0, 1L, listOf(bid(30190, Int.MAX_VALUE + 1L)))
        }
    }

    @Test
    fun `int32 boundary values are accepted`() {
        val row = BookCodec.encode(0, 1L, listOf(ask(Int.MAX_VALUE.toLong(), Int.MAX_VALUE.toLong())))
        assertContentEquals(intArrayOf(Int.MAX_VALUE), row.askPrices)
        assertContentEquals(intArrayOf(Int.MAX_VALUE), row.askQtys)
    }
}
