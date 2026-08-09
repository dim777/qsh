package tech.ineb.qsh.qsh

import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import java.sql.Connection
import java.sql.DriverManager
import java.time.LocalDate
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Repository round-trip against a real TimescaleDB.
 *
 * Two things here genuinely cannot be checked without a database:
 *  - the `int[]` <-> [IntArray] binding (jOOQ generates boxed `Integer[]`, and the
 *    boxing/unboxing bridge is hand-written), and
 *  - the migration scripts themselves, run over a connection pinned to
 *    `currentSchema=md` exactly as the app connects — the condition that previously broke
 *    `tsdb-1.0.sql` with "function by_range(unknown, interval) does not exist".
 *
 * @author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class QshRepositoryIT {

    private lateinit var pg: PostgreSQLContainer<*>
    private lateinit var conn: Connection
    private lateinit var repo: QshRepository

    private val sber = "SBER"
    private val day: LocalDate = LocalDate.parse("2026-06-23")

    @BeforeAll
    fun setUp() {
        pg = PostgreSQLContainer(
            DockerImageName.parse("timescale/timescaledb:latest-pg17")
                .asCompatibleSubstituteFor("postgres")
        ).withDatabaseName("md_db").withUsername("postgres").withPassword("password")
        pg.start()

        // currentSchema=md mirrors application.yml. md does not exist yet — the changelog
        // creates it — which is precisely the situation that tripped the Timescale script.
        conn = DriverManager.getConnection("${pg.jdbcUrl}&currentSchema=md", "postgres", "password")
        exec(readSql("db/changelog/sql/changelog-1.0.sql"))
        exec(readSql("db/changelog/sql/tsdb-1.0.sql"))

        repo = QshRepository(DSL.using(conn, SQLDialect.POSTGRES))
    }

    @AfterAll
    fun tearDown() {
        if (::conn.isInitialized) conn.close()
        if (::pg.isInitialized) pg.stop()
    }

    private fun readSql(path: String): String =
        checkNotNull(javaClass.classLoader.getResourceAsStream(path)) { "missing $path" }
            .use { it.readBytes().toString(Charsets.UTF_8) }

    /** Strip `--` comments before splitting: some of them contain semicolons. */
    private fun exec(sql: String) {
        val stripped = sql.lineSequence().map { it.substringBefore("--") }.joinToString("\n")
        conn.createStatement().use { st ->
            stripped.split(';').map { it.trim() }.filter { it.isNotEmpty() }.forEach { st.execute(it) }
        }
    }

    private fun row(seq: Int, tsMs: Long, bids: List<Pair<Int, Int>>, asks: List<Pair<Int, Int>>) =
        QuoteRow(
            seq, tsMs,
            bids.map { it.first }.toIntArray(), bids.map { it.second }.toIntArray(),
            asks.map { it.first }.toIntArray(), asks.map { it.second }.toIntArray(),
        )

    // ── the migration itself ──────────────────────────────────────────────────────

    @Test
    fun `migrations create hypertables with compression enabled`() {
        conn.createStatement().use { st ->
            st.executeQuery(
                "select hypertable_name, compression_enabled from timescaledb_information.hypertables order by 1"
            ).use { rs ->
                val found = buildList { while (rs.next()) add(rs.getString(1) to rs.getBoolean(2)) }
                assertEquals(
                    listOf("qsh_auxinfo" to true, "qsh_deal" to true, "qsh_quote" to true), found,
                    "all three raw tables must be compressed hypertables"
                )
            }
        }
    }

    /** The index we deliberately removed must stay removed — it cost 11 MB/table/day. */
    @Test
    fun `no redundant ts_ms pagination index exists`() {
        conn.createStatement().use { st ->
            st.executeQuery("select indexname from pg_indexes where schemaname='md'").use { rs ->
                val idx = buildList { while (rs.next()) add(rs.getString(1)) }
                assertTrue(
                    idx.none { it.endsWith("_page_idx") },
                    "ts_ms pagination indexes should be gone (seq is monotonic in ts_ms): $idx"
                )
            }
        }
    }

    // ── array round-trip ──────────────────────────────────────────────────────────

    @Test
    fun `book arrays survive insert and read`() {
        repo.deleteQuotes(sber, day)
        val written = row(
            0, 1782187184037L,
            bids = listOf(30192 to 3, 30191 to 5, 30188 to 4),
            asks = listOf(30193 to 11683, 30199 to 20, 30204 to 3),
        )
        repo.insertQuotes(sber, day, listOf(written))

        val read = repo.pageQuotes(sber, day, 0, 10).single()
        assertEquals(written, read, "QuoteRow must round-trip through Postgres unchanged")
        assertContentEquals(intArrayOf(30192, 30191, 30188), read.bidPrices)
        assertContentEquals(intArrayOf(11683, 20, 3), read.askQtys)
    }

    /** Empty sides are real (min observed book was 87 bytes) — must not come back null. */
    @Test
    fun `empty sides round-trip as empty arrays, not nulls`() {
        repo.deleteQuotes(sber, day)
        repo.insertQuotes(sber, day, listOf(row(0, 1L, bids = listOf(30190 to 7), asks = emptyList())))

        val read = repo.pageQuotes(sber, day, 0, 10).single()
        assertContentEquals(intArrayOf(30190), read.bidPrices)
        assertEquals(0, read.askPrices.size)
        assertEquals(0, read.askQtys.size)
        assertEquals(0L, BookCodec.decode(read).askVolume)
    }

    @Test
    fun `int32 extremes survive the binding`() {
        repo.deleteQuotes(sber, day)
        repo.insertQuotes(sber, day, listOf(
            row(0, 1L, bids = listOf(Int.MAX_VALUE to Int.MAX_VALUE), asks = listOf(1 to 1))
        ))
        val read = repo.pageQuotes(sber, day, 0, 10).single()
        assertContentEquals(intArrayOf(Int.MAX_VALUE), read.bidPrices)
        assertContentEquals(intArrayOf(Int.MAX_VALUE), read.bidQtys)
    }

    // ── pagination ────────────────────────────────────────────────────────────────

    @Test
    fun `pages are seq-ordered and do not overlap or skip rows`() {
        repo.deleteQuotes(sber, day)
        // insert out of order, and with duplicate ts_ms, to prove seq drives the ordering
        val rows = (0 until 25).map { row(it, 1_000L + it / 5, listOf(30_000 + it to it + 1), emptyList()) }
        repo.insertQuotes(sber, day, rows.shuffled())

        val page0 = repo.pageQuotes(sber, day, 0, 10)
        val page1 = repo.pageQuotes(sber, day, 10, 10)
        val page2 = repo.pageQuotes(sber, day, 20, 10)

        assertEquals((0..9).toList(), page0.map { it.seq })
        assertEquals((10..19).toList(), page1.map { it.seq })
        assertEquals((20..24).toList(), page2.map { it.seq }, "last page is partial")
        val all = (page0 + page1 + page2).map { it.seq }
        assertEquals(all.distinct(), all, "no row may appear on two pages")
        assertEquals((0..24).toList(), all, "no row may be skipped")
    }

    @Test
    fun `re-ingesting a day replaces rather than duplicates`() {
        repo.deleteQuotes(sber, day)
        val first = (0 until 5).map { row(it, 1_000L + it, listOf(30_000 to 1), emptyList()) }
        repo.insertQuotes(sber, day, first)
        assertEquals(5, repo.metaQuotes(sber, day).count)

        // what QshIngestService does on re-ingest
        repo.deleteQuotes(sber, day)
        repo.insertQuotes(sber, day, first)
        assertEquals(5, repo.metaQuotes(sber, day).count, "delete-then-insert must be idempotent")
    }

    @Test
    fun `meta reports count and the ts_ms bounds`() {
        repo.deleteQuotes(sber, day)
        repo.insertQuotes(sber, day, (0 until 4).map {
            row(it, 5_000L + it * 10, listOf(30_000 to 1), emptyList())
        })
        val meta = repo.metaQuotes(sber, day)
        assertEquals(4, meta.count)
        assertEquals(5_000L, meta.minTsMs)
        assertEquals(5_030L, meta.maxTsMs)
    }

    @Test
    fun `another security's rows are not returned`() {
        repo.deleteQuotes(sber, day)
        repo.deleteQuotes("GAZP", day)
        repo.insertQuotes(sber, day, listOf(row(0, 1L, listOf(30_000 to 1), emptyList())))
        repo.insertQuotes("GAZP", day, listOf(row(0, 1L, listOf(17_000 to 9), emptyList())))

        assertEquals(1, repo.pageQuotes(sber, day, 0, 10).size)
        assertContentEquals(intArrayOf(30_000), repo.pageQuotes(sber, day, 0, 10).single().bidPrices)
        assertContentEquals(intArrayOf(17_000), repo.pageQuotes("GAZP", day, 0, 10).single().bidPrices)
    }
}
