package tech.ineb.qsh.services

import org.slf4j.LoggerFactory.getLogger
import org.springframework.stereotype.Service
import tech.ineb.qsh.helpers.BinaryOpsHelper.Companion.toLong
import tech.ineb.qsh.helpers.DateTimeHelper.Companion.toDateTime
import tech.ineb.qsh.helpers.GrowingNumbersHelper.Companion.readGrowing
import tech.ineb.qsh.model.MarketData
import tech.ineb.qsh.model.QshFile
import tech.ineb.qsh.stream.StreamHandler
import java.io.BufferedInputStream
import java.io.InputStream
import java.nio.file.Path
import java.util.zip.GZIPInputStream


/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@Service
class CommonFilesService(private val streamHandlers: Map<String, StreamHandler<MarketData>>) : FileService {
    val header = "QScalp History Data".toByteArray(Charsets.US_ASCII)
    var lastMillis: Long = 0

    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        @JvmStatic
        private val log = getLogger(javaClass.enclosingClass)
    }

    override fun read(file: QshFile): Int {
        val path = Path.of(file.filePath)
        val bufferedInputStream = BufferedInputStream(GZIPInputStream(path.toFile().inputStream()))

        validateHeader(bufferedInputStream)
        validateVersion(bufferedInputStream)

        val qshWriterAppName = readString(bufferedInputStream)
        val qshWriterComment = readString(bufferedInputStream)
        log.info("Qsh qshWriterAppName = $qshWriterAppName, qshWriterComment = $qshWriterComment")

        lastMillis = toLong(bufferedInputStream) / 10000
        val recDateTime = toDateTime(lastMillis * 10000)

        log.info("Start rec localDate = $recDateTime")

        val n = bufferedInputStream.read()
        log.info("Number of streams = $n")

        for (i in 1..n) {
            log.debug("Stream number $i")
            when (bufferedInputStream.read()) {
                0x10 -> readQuotesStream(bufferedInputStream)
                0x20 -> readDealStream(bufferedInputStream)
                0x70 -> {
                    log.info("OrdLog = 0x70")
                }
                else -> {
                    log.info("Undefined stream")
                }
            }
        }

        return -1
    }

    /**
     * Read quotes stream
     */
    private fun readQuotesStream(bufferedInputStream: BufferedInputStream): Int {
        log.info("Quotes = 0x10")
        val security = readSecurity(bufferedInputStream)
        log.info("Security = $security")

        lastMillis = readGrowing(lastMillis, bufferedInputStream)

        val localDateTime = toDateTime(lastMillis * 10000)
        log.info("lastMillis = $localDateTime")

        val streamHandler = streamHandlers["quotesStream"]
        val quotes = streamHandler!!.apply(bufferedInputStream)
        log.info("Quotes size = $quotes.size")

        return quotes.size
    }

    /**
     * Process deal stream
     */
    private fun readDealStream(bufferedInputStream: BufferedInputStream): Int {
        log.info("Deals = 0x20")
        val security = readSecurity(bufferedInputStream)
        log.info("Security = $security")

        lastMillis = readGrowing(lastMillis, bufferedInputStream)

        val localDateTime = toDateTime(lastMillis * 10000)
        log.info("lastMillis = $localDateTime")

        val streamHandler = streamHandlers["dealStream"]
        val deals = streamHandler!!.apply(bufferedInputStream)
        log.info("Deals size = $deals.size")

        return deals.size
    }

    /**
     * Validate version
     */
    private fun validateVersion(inputStream: InputStream) {
        val version = inputStream.read()
        require(version == 4) {
            log.info("Version is $version")
        }
    }

    /**
     * Validate header for qsh file
     */
    private fun validateHeader(inputStream: InputStream) {
        val offset = header.size
        val byteArray = ByteArray(offset)
        inputStream.read(byteArray, 0, offset)

        require(header.contentEquals(byteArray)) {
            log.info("Header is ok")
        }
    }

    fun longToBytes(l: Long): ByteArray? {
        var l = l
        val result = ByteArray(8)
        for (i in 7 downTo 0) {
            result[i] = (l and 0xFF).toByte()
            l = l shr 8
        }
        return result
    }
}