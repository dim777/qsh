package tech.ineb.qsh.reader

/**
 * LEB128 / ULEB128 variable-length integer codecs, ported from QScalp's
 * `Internals/Leb128.cs` and `Internals/ULeb128.cs`.
 *
 * These are the wire primitives the QSH v4 format is built on. Signed values use
 * sign extension on the final group; unsigned values are a plain base-128 pack.
 */
object Leb128 {
    /** Sentinel used by the "growing" codec — an unsigned value of exactly this
     *  size means "the real delta follows as a signed LEB128". 4 groups of 7 bits. */
    const val MAX_4B_VALUE: Long = 268435455L // 0x0FFFFFFF

    /** Signed LEB128 (QScalp `Leb128.Read`). */
    fun readSigned(input: ByteReader): Long {
        var value = 0L
        var shift = 0
        while (true) {
            val b = input.readUByte()
            value = value or ((b.toLong() and 0x7F) shl shift)
            shift += 7
            if (b and 0x80 == 0) {
                // sign-extend if the sign bit of the final group is set
                if (shift < 64 && (b and 0x40) != 0) {
                    value = value or -(1L shl shift)
                }
                return value
            }
        }
    }

    /** Unsigned LEB128 (QScalp `ULeb128.Read`). Also the .NET 7-bit-encoded-int
     *  used as the length prefix of `BinaryReader.ReadString`. */
    fun readUnsigned(input: ByteReader): Long {
        var value = 0L
        var shift = 0
        while (true) {
            val b = input.readUByte()
            value = value or ((b.toLong() and 0x7F) shl shift)
            if (b and 0x80 == 0) return value
            shift += 7
        }
    }
}
