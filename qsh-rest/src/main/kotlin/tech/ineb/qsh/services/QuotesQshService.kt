package tech.ineb.qsh.services

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tech.ineb.qsh.helpers.GrowingNumbersHelper
import tech.ineb.qsh.model.Quote
import tech.ineb.qsh.model.Quotes
import tech.ineb.qsh.stream.QuotesStream
import java.io.InputStream

@Service
class QuotesQshService : QuotesService {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        @JvmStatic
        private val log = LoggerFactory.getLogger(javaClass.enclosingClass)
    }

    override fun process(inputStream: InputStream, quotesStream: QuotesStream): Quotes {
        var lastPrice = 0
        val quotes = Quotes()

        val quotesCount = GrowingNumbersHelper.readLeb128(inputStream)
        for (i in 0..quotesCount) {
            lastPrice += GrowingNumbersHelper.readLeb128(inputStream).toInt()
            val v = GrowingNumbersHelper.readLeb128(inputStream)
            if (v == 0L) {
                quotes.remove(lastPrice)
            } else {
                quotes[lastPrice] = v.toInt()
            }
        }
        return quotes
    }
}