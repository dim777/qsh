package tech.ineb.qsh.reader

import java.io.Closeable
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * QSH v4 reader — a pull-model port of QScalp `Reader/QshReader.cs` +
 * `Reader/V4/QshReaderImpl.cs`.
 *
 * Usage:
 * ```
 * QshReader.open(path).use { r ->
 *     while (true) { val rec = r.read() ?: break; /* ... */ }
 * }
 * ```
 *
 * All emitted timestamps ([QshRecord.timeMs]) are **Unix epoch milliseconds**.
 * Internally the format stores .NET "ticks since 0001-01-01"; the reader converts
 * at the boundary via [DOTNET_EPOCH_OFFSET_MS].
 */
class QshReader private constructor(
    private val reader: ByteReader,
    private val closeable: Closeable?,
    val header: QshHeader,
    private val streams: List<QshStream>,
) : Closeable {

    // Record-frame time, in .NET ms-since-0001, carried across records (growing).
    private var lastFrameMs: Long

    init {
        // Seed the growing frame clock from the header's recording time (ms/0001).
        lastFrameMs = header.recordedAtMs
    }

    /** Read the next record, or null at end of file. */
    fun read(): QshRecord? {
        if (reader.atEof()) return null
        lastFrameMs = reader.readGrowing(lastFrameMs)
        val idx = if (streams.size > 1) reader.readUByte() else 0
        val stream = streams[idx]
        val data = stream.read(reader, lastFrameMs)
        return QshRecord(
            timeMs = dotnetMsToUnixMs(lastFrameMs),
            streamIndex = idx,
            type = stream.type,
            data = data,
        )
    }

    override fun close() {
        closeable?.close()
    }

    companion object {
        /** ms from 0001-01-01 to 1970-01-01 (= 621355968000000000 ticks / 10000). */
        const val DOTNET_EPOCH_OFFSET_MS: Long = 62135596800000L

        /** QSH format version this reader supports. */
        const val SUPPORTED_VERSION = 4

        fun dotnetMsToUnixMs(ms: Long): Long = ms - DOTNET_EPOCH_OFFSET_MS

        fun open(path: Path): QshReader {
            val fis = Files.newInputStream(path)
            return try {
                openStream(QshFile.openDataStream(fis), fis)
            } catch (t: Throwable) {
                fis.close()
                throw t
            }
        }

        fun open(path: String): QshReader = open(Path.of(path))

        /**
         * Build a reader over an already-decompressed, post-signature stream.
         * [owner] (if any) is closed when the reader is closed.
         */
        fun openStream(dataStream: InputStream, owner: Closeable? = null): QshReader {
            val r = ByteReader(dataStream)

            val version = r.readUByte()
            require(version == SUPPORTED_VERSION) {
                "unsupported QSH version $version (only v$SUPPORTED_VERSION is implemented)"
            }

            val appName = r.readString()
            val comment = r.readString()
            val recordedTicks = r.readInt64()      // .NET DateTime ticks (100ns)
            val recordedMs = recordedTicks / 10000  // → .NET ms since 0001
            val streamCount = r.readUByte()

            val streams = ArrayList<QshStream>(streamCount)
            val types = ArrayList<StreamType>(streamCount)
            repeat(streamCount) {
                val st = StreamType.from(r.readUByte())
                types.add(st)
                streams.add(makeStream(st, r))
            }

            val head = QshHeader(
                appName = appName,
                comment = comment,
                recordedAtMs = recordedMs,
                streamCount = streamCount,
                streamTypes = types,
            )
            return QshReader(r, owner, head, streams)
        }

        /** Per-stream constructors also consume the stream's Security header. */
        private fun makeStream(type: StreamType, header: ByteReader): QshStream = when (type) {
            StreamType.QUOTES -> QuotesStream(header)
            StreamType.DEALS -> DealsStream(header)
            StreamType.AUX_INFO -> AuxInfoStream(header)
            else -> throw UnsupportedOperationException(
                "QSH stream $type is not yet supported by this reader"
            )
        }
    }
}
