package tech.ineb.qsh.reader

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.PushbackInputStream
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * Container framing, ported from QScalp `Internals/QshFile.cs`.
 *
 * A .qsh payload begins with the ASCII signature "QScalp History Data". The bytes
 * may be stored raw, GZip-compressed, or raw-DEFLATE-compressed; [openDataStream]
 * sniffs the signature and, if absent, transparently decompresses.
 */
object QshFile {
    private val SIGNATURE = "QScalp History Data".toByteArray(Charsets.US_ASCII)

    /**
     * Return a decompressed stream positioned immediately after the signature and
     * ready to read the format version byte. Accepts raw, GZip, or DEFLATE input.
     */
    fun openDataStream(raw: InputStream): InputStream {
        val buffered = BufferedInputStream(raw)
        // Peek enough bytes to test the signature / gzip magic without consuming.
        val pb = PushbackInputStream(buffered, 2)
        val b0 = pb.read()
        val b1 = pb.read()
        if (b0 < 0) throw IllegalArgumentException("empty QSH stream")
        if (b1 >= 0) pb.unread(b1)
        pb.unread(b0)

        val decoded: InputStream = when {
            // GZip magic 0x1F 0x8B
            b0 == 0x1F && b1 == 0x8B -> GZIPInputStream(pb)
            // Raw signature 'Q' 'S' → uncompressed
            b0 == 'Q'.code && b1 == 'S'.code -> pb
            // Otherwise assume raw DEFLATE (nowrap)
            else -> InflaterInputStream(pb, Inflater(true))
        }
        return skipSignature(decoded)
    }

    /** Consume and validate the "QScalp History Data" prefix. */
    private fun skipSignature(input: InputStream): InputStream {
        val buffered = if (input.markSupported()) input else BufferedInputStream(input)
        val sig = ByteArray(SIGNATURE.size)
        var off = 0
        while (off < sig.size) {
            val n = buffered.read(sig, off, sig.size - off)
            require(n >= 0) { "QSH stream truncated before signature" }
            off += n
        }
        require(sig.contentEquals(SIGNATURE)) {
            "not a QScalp history stream (bad signature: ${String(sig, Charsets.US_ASCII)})"
        }
        return buffered
    }

    /** Convenience for tests: wrap an in-memory byte array. */
    fun openDataStream(bytes: ByteArray): InputStream = openDataStream(ByteArrayInputStream(bytes))
}
