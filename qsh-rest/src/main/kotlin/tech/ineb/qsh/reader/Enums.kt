package tech.ineb.qsh.reader

/** QScalp `Internals/StreamType.cs` — the per-stream type tag in the header. */
enum class StreamType(val code: Int) {
    QUOTES(0x10),
    DEALS(0x20),
    OWN_ORDERS(0x30),
    OWN_TRADES(0x40),
    MESSAGES(0x50),
    AUX_INFO(0x60),
    ORD_LOG(0x70);

    companion object {
        fun from(code: Int): StreamType =
            entries.firstOrNull { it.code == code }
                ?: throw IllegalArgumentException("unknown QSH stream type 0x%02X".format(code))
    }
}

/** QScalp `DataTypes.cs` DealType. */
enum class DealType(val code: Int) {
    UNKNOWN(0), BUY(1), SELL(2);

    companion object {
        fun from(code: Int): DealType = when (code) {
            1 -> BUY
            2 -> SELL
            else -> UNKNOWN
        }
    }
}

/**
 * QScalp `DataTypes.cs` QuoteType. In the sparse book map a positive volume is an
 * ask, a negative volume is a bid (see `RawQuotes.cs`); the best levels sit at the
 * ask/bid boundary.
 */
enum class QuoteType { UNKNOWN, FREE, SPREAD, ASK, BID, BEST_ASK, BEST_BID }

/** QScalp `Internals/Flags.cs` DealFlags — bit layout of a Deals record header. */
object DealFlags {
    const val TYPE = 0x03      // low two bits: DealType
    const val DATE_TIME = 0x04
    const val ID = 0x08
    const val ORDER_ID = 0x10
    const val PRICE = 0x20
    const val VOLUME = 0x40
    const val OI = 0x80
}

/** QScalp `Internals/Flags.cs` AuxInfoFlags — bit layout of an AuxInfo record. */
object AuxInfoFlags {
    const val DATE_TIME = 0x01
    const val ASK_TOTAL = 0x02
    const val BID_TOTAL = 0x04
    const val OI = 0x08
    const val PRICE = 0x10
    const val SESSION_INFO = 0x20
    const val RATE = 0x40
    const val MESSAGE = 0x80
}
