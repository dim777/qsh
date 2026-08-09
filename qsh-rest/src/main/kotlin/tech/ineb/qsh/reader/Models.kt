package tech.ineb.qsh.reader

/**
 * Parsed QSH domain types, ported from QScalp `DataTypes.cs`.
 *
 * All timestamps are **Unix epoch milliseconds** (the reader converts .NET ticks
 * to Unix ms at the boundary — see [QshReader]).
 */

/** A single order-book level. `volume` > 0 = ask, < 0 = bid (raw QScalp sign). */
data class Quote(
    val price: Long,
    val volume: Long,
    val type: QuoteType,
)

/** A single trade print. */
data class Deal(
    val timeMs: Long,
    val id: Long,
    val orderId: Long,
    val type: DealType,
    val price: Long,
    val volume: Long,
    val openInterest: Long,
)

/** A session-info / aux record. */
data class AuxInfo(
    val timeMs: Long,
    val price: Long,
    val askTotal: Long,
    val bidTotal: Long,
    val openInterest: Long,
    val hiLimit: Long,
    val loLimit: Long,
    val deposit: Double,
    val rate: Double,
    val message: String,
)

/** One decoded record emitted by [QshReader.read]. */
data class QshRecord(
    val timeMs: Long,
    val streamIndex: Int,
    val type: StreamType,
    /** [List]<[Quote]> for QUOTES, [Deal] for DEALS, [AuxInfo] for AUX_INFO. */
    val data: Any,
)

/** File-level metadata parsed from the QSH header. */
data class QshHeader(
    val appName: String,
    val comment: String,
    val recordedAtMs: Long,
    val streamCount: Int,
    val streamTypes: List<StreamType>,
)
