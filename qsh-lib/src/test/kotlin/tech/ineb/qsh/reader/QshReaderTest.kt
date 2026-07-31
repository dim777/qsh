package tech.ineb.qsh.reader

import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tech.ineb.qsh.backtest.QshBacktestReader
import java.nio.file.Files
import java.nio.file.Path

/**
 * Smoke tests against real QScalp fixtures (SBER, 2024-02-16). These verify the
 * ported v4 decoder produces monotonically-increasing Unix timestamps and
 * well-formed records for each of the three streams.
 */
class QshReaderTest {

    private fun fixture(name: String): Path {
        val url = requireNotNull(javaClass.classLoader.getResource("files/$name")) {
            "missing test fixture files/$name"
        }
        return Path.of(url.toURI())
    }

    @Test
    fun `reads quotes stream with sane header and ordering`() {
        QshReader.open(fixture("SBER.2024-02-16.Quotes.qsh")).use { r ->
            assertEquals(StreamType.QUOTES, r.header.streamTypes.single())
            var count = 0
            var lastTs = Long.MIN_VALUE
            var nonEmpty = 0
            while (true) {
                val rec = r.read() ?: break
                assertTrue(rec.timeMs >= lastTs, "timestamps must not go backwards")
                lastTs = rec.timeMs
                @Suppress("UNCHECKED_CAST")
                if ((rec.data as List<Quote>).isNotEmpty()) nonEmpty++
                count++
            }
            assertAll(
                { assertTrue(count > 0, "expected some quote records") },
                { assertTrue(nonEmpty > 0, "expected a populated book at some point") },
                // 2024-02-16 in Unix ms is ~1.70e12 ± a day
                { assertTrue(lastTs in 1_707_000_000_000L..1_709_000_000_000L, "ts=$lastTs") },
            )
        }
    }

    @Test
    fun `reads deals stream with buy or sell prints`() {
        QshReader.open(fixture("SBER.2024-02-16.Deals.qsh")).use { r ->
            assertEquals(StreamType.DEALS, r.header.streamTypes.single())
            var count = 0
            var sided = 0
            while (true) {
                val rec = r.read() ?: break
                val d = rec.data as Deal
                if (d.type == DealType.BUY || d.type == DealType.SELL) sided++
                if (d.price != 0L) count++
            }
            assertTrue(count > 0, "expected priced deals")
            assertTrue(sided > 0, "expected buy/sell tagged deals")
        }
    }

    @Test
    fun `reads auxinfo stream`() {
        QshReader.open(fixture("SBER.2024-02-16.AuxInfo.qsh")).use { r ->
            assertEquals(StreamType.AUX_INFO, r.header.streamTypes.single())
            var seen = 0
            while (true) {
                val rec = r.read() ?: break
                assertNotNull(rec.data as AuxInfo)
                seen++
            }
            assertTrue(seen > 0, "expected aux records")
        }
    }

    @Test
    fun `backtest facade merges quotes and deals into time-ordered json`() {
        val reader = QshBacktestReader(
            fixture("SBER.2024-02-16.Quotes.qsh").toString(),
            fixture("SBER.2024-02-16.Deals.qsh").toString(),
            "SBER", "TQBR",
        )
        reader.use {
            var lastTs = Long.MIN_VALUE
            var quotes = 0
            var deals = 0
            var line = it.nextJson()
            while (line != null) {
                val ts = Regex("\"ts\":(\\d+)").find(line)!!.groupValues[1].toLong()
                assertTrue(ts >= lastTs, "merged stream must be time-ordered")
                lastTs = ts
                if (line.contains("\"kind\":\"quote\"")) quotes++ else deals++
                line = it.nextJson()
            }
            assertTrue(quotes > 0 && deals > 0, "expected both quote and deal events")
        }
    }
}
