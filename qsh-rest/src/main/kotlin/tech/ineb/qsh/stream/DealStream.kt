package tech.ineb.qsh.stream

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import tech.ineb.qsh.ex.EndOfStreamEx
import tech.ineb.qsh.helpers.GrowingNumbersHelper.Companion.readGrowing
import tech.ineb.qsh.model.Deal
import tech.ineb.qsh.model.MarketData
import tech.ineb.qsh.services.DealService
import java.io.InputStream

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@Component
class DealStream(private val dealService: DealService) : StreamHandler<MarketData> {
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

    /**
     * todo: refactor asap
     */
    override fun apply(inputStream: InputStream): List<Deal> {
        val deals = mutableListOf<Deal>()
        do {
            try {
                val deal = dealService.process(inputStream, this)
                lastMillis = readGrowing(lastMillis, inputStream)
                log.debug("Deal = '{}'", deal)
                deals.add(deal)
            } catch (ex: EndOfStreamEx) {
                log.info("Deals stream processed")
                return deals;
            }

        } while (true)
    }
}