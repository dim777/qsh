package tech.ineb.qsh.services

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tech.ineb.qsh.helpers.DateTimeHelper.Companion.toDateTime
import tech.ineb.qsh.helpers.GrowingNumbersHelper.Companion.readGrowing
import tech.ineb.qsh.helpers.GrowingNumbersHelper.Companion.readLeb128
import tech.ineb.qsh.model.Deal
import tech.ineb.qsh.model.DealFlags
import tech.ineb.qsh.model.DealType
import tech.ineb.qsh.stream.DealStream
import java.io.InputStream

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@Service
class QshDealService : DealService {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        @JvmStatic
        private val log = LoggerFactory.getLogger(javaClass.enclosingClass)
    }

    override fun process(inputStream: InputStream, dealStream: DealStream): Deal {
        val f = inputStream.read()

        if ((f and DealFlags.DATE_TIME.getValue()) != 0) {
            dealStream.lastMillis = readGrowing(dealStream.lastMillis, inputStream)
        }

        if ((f and DealFlags.ID.getValue()) != 0) {
            dealStream.lastId = readGrowing(dealStream.lastId, inputStream)
        }

        if ((f and DealFlags.ORDER_ID.getValue()) != 0) {
            dealStream.lastOrderId += readLeb128(inputStream)
        }

        if ((f and DealFlags.PRICE.getValue()) != 0) {
            dealStream.lastPrice += readLeb128(inputStream).toInt()
        }

        if ((f and DealFlags.VOLUME.getValue()) != 0) {
            dealStream.lastVolume = readLeb128(inputStream).toInt()
        }

        if ((f and DealFlags.OPEN_INTEREST.getValue()) != 0) {
            dealStream.lastOpenInterest += readLeb128(inputStream).toInt()
        }

        val dealTypeCode = f and DealFlags.TYPE.getValue()
        val deal = Deal(
            dealStream.lastId,
            dealStream.lastPrice,
            dealStream.lastVolume,
            DealType.getByCode(dealTypeCode),
            toDateTime(dealStream.lastMillis * 10000)
        )
        deal.orderId = dealStream.lastOrderId
        deal.openInterest = dealStream.lastOpenInterest
        log.debug("Get following deal = '{}'", deal)
        return deal
    }
}