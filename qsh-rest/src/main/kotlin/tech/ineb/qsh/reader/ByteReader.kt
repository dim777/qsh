package tech.ineb.qsh.reader

import java.io.EOFException
import java.io.InputStream
import java.io.PushbackInputStream

/**
 * Low-level cursor over the decompressed QSH byte stream. Mirrors the pieces of
 * .NET `BinaryReader` + QScalp's `Reader/V4/DataReader.cs` that the v4 format uses:
 *
 *  - little-endian `Int64` / `Double`
 *  - `ReadString` = 7-bit-encoded length prefix + UTF-8 bytes
 *  - the "growing" delta codec (`ReadGrowing`) used for monotonically increasing
 *    fields (timestamps, ids)
 *
 * Not thread-safe; drive it from a single reader loop.
 */
class ByteReader(stream: InputStream) {
    private val src = PushbackInputStream(stream, 1)

    /** Read one byte as an unsigned int in 0..255, throwing at EOF. */
    fun readUByte(): Int {
        val b = src.read()
        if (b < 0) throw EOFException("unexpected end of QSH stream")
        return b
    }

    /** True when the stream is exhausted (no more records). */
    fun atEof(): Boolean {
        val b = src.read()
        if (b < 0) return true
        src.unread(b)
        return false
    }

    /** .NET BinaryReader.ReadInt64 — little-endian signed 64-bit. */
    fun readInt64(): Long {
        var result = 0L
        for (i in 0 until 8) {
            result = result or (readUByte().toLong() shl (8 * i))
        }
        return result
    }

    /** .NET BinaryReader.ReadDouble — little-endian IEEE-754. */
    fun readDouble(): Double = Double.fromBits(readInt64())

    /**
     * .NET BinaryReader.ReadString — a 7-bit-encoded-int byte length followed by
     * that many UTF-8 bytes.
     */
    fun readString(): String {
        val len = Leb128.readUnsigned(this).toInt()
        if (len == 0) return ""
        val buf = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = src.read(buf, off, len - off)
            if (n < 0) throw EOFException("unexpected EOF reading string of $len bytes")
            off += n
        }
        return String(buf, Charsets.UTF_8)
    }

    /** Signed LEB128 delta. */
    fun readLeb128(): Long = Leb128.readSigned(this)

    /** Unsigned LEB128. */
    fun readUleb128(): Long = Leb128.readUnsigned(this)

    /**
     * QScalp `DataReader.ReadGrowing` — read a monotonically-growing value given
     * its previous value. An unsigned offset is read first; the sentinel
     * [Leb128.MAX_4B_VALUE] means "a signed correction follows" (allows the value
     * to step backwards), otherwise the offset is simply added.
     */
    fun readGrowing(lastValue: Long): Long {
        val offset = readUleb128()
        return if (offset == Leb128.MAX_4B_VALUE) {
            lastValue + readLeb128()
        } else {
            lastValue + offset
        }
    }

    /**
     * The "relative growing" variant used for millisecond timestamps in the
     * record header. Identical shape to [readGrowing]; kept as a distinct name to
     * match the C# source intent.
     */
    fun readRelativeMs(lastMs: Long): Long = readGrowing(lastMs)
}
