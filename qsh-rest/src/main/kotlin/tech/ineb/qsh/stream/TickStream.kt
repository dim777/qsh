package tech.ineb.qsh.stream

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import tech.ineb.qsh.ex.EndOfStreamEx
import tech.ineb.qsh.helpers.GrowingNumbersHelper.Companion.readGrowing
import tech.ineb.qsh.model.MarketData
import tech.ineb.qsh.model.Quote
import tech.ineb.qsh.services.TickService
import java.io.InputStream

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@Component
class TickStream(private val tickService: TickService) : StreamHandler<MarketData> {
    var lastMillis: Long = 0
    var lastId: Long = 0
    var lastOrderId: Long = 0
    var lastPrice = 0
    var lastVolume = 0
    var lastOpenInterest = 0

    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        @JvmStatic
        private val log = LoggerFactory.getLogger(javaClass.enclosingClass)
    }

    override fun apply(inputStream: InputStream): List<Quote> {
        val quotes = mutableListOf<Quote>()
        do {
            try {
                val tick = tickService.process(inputStream, this)
                lastMillis = readGrowing(lastMillis, inputStream)
                log.debug("$tick")
                val quote = Quote(1.0, 0.0, 0.1, 0.4)
                quotes.add(quote)
                return quotes
            } catch (ex: EndOfStreamEx) {
                log.info("Quotes stream processed")
            }
        } while (true)
    }
}