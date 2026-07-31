package tech.ineb.qsh.stream

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import tech.ineb.qsh.ex.EndOfStreamEx
import tech.ineb.qsh.model.MarketData
import tech.ineb.qsh.model.MarketOrder
import tech.ineb.qsh.services.QuotesService
import java.io.InputStream

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@Component
class QuotesStream(private val quotesService: QuotesService) : StreamHandler<MarketData> {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        @JvmStatic
        private val log = LoggerFactory.getLogger(javaClass.enclosingClass)
    }

    override fun apply(inputStream: InputStream): List<MarketOrder?> {
        var marketOrders = emptyList<MarketOrder?>()
        try {
            val quotes = quotesService.process(inputStream, this)
            marketOrders = quotes.getQuotes().toList()
            return marketOrders
        } catch (ex: EndOfStreamEx) {
            log.info("Quotes stream processed")
        }
        return marketOrders
    }
}