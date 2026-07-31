package tech.ineb.qsh.services

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tech.ineb.qsh.helpers.DateTimeHelper.Companion.toDateTime
import tech.ineb.qsh.helpers.GrowingNumbersHelper.Companion.readGrowing
import tech.ineb.qsh.helpers.GrowingNumbersHelper.Companion.readLeb128
import tech.ineb.qsh.mapping.TickMapper
import tech.ineb.qsh.model.*
import tech.ineb.qsh.repository.TicksRepository
import tech.ineb.qsh.stream.TickStream
import java.io.InputStream
import java.time.LocalDateTime
import java.time.ZonedDateTime

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@Service
class QshTickService(
        private val ticksRepository: TicksRepository,
        private val tickMapper: TickMapper
) : TickService {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        @JvmStatic
        private val log = LoggerFactory.getLogger(javaClass.enclosingClass)
    }

    override fun process(inputStream: InputStream, tickStream: TickStream): TickDTO {
        val n = inputStream.read()

        for (i in 1..n) {
            log.debug("Tick sequence $i")
            tickStream.lastPrice += readLeb128(inputStream).toInt()
            when (readLeb128(inputStream)) {
                0L -> {

                }
                else -> {

                }
            }
        }

        val f = inputStream.read()

        if ((f and DealFlags.DATE_TIME.getValue()) != 0) {
            tickStream.lastMillis = readGrowing(tickStream.lastMillis, inputStream)
        }

        if ((f and DealFlags.ID.getValue()) != 0) {
            tickStream.lastId = readGrowing(tickStream.lastId, inputStream)
        }

        if ((f and DealFlags.ORDER_ID.getValue()) != 0) {
            tickStream.lastOrderId += readLeb128(inputStream)
        }

        if ((f and DealFlags.PRICE.getValue()) != 0) {
            tickStream.lastPrice += readLeb128(inputStream).toInt()
        }

        if ((f and DealFlags.VOLUME.getValue()) != 0) {
            tickStream.lastVolume = readLeb128(inputStream).toInt()
        }

        if ((f and DealFlags.OPEN_INTEREST.getValue()) != 0) {
            tickStream.lastOpenInterest += readLeb128(inputStream).toInt()
        }

        //todo: should be done
//        val dealTypeCode = f and DealFlags.TYPE.getValue()
//        val deal = Deal(tickStream.lastId,
//                tickStream.lastPrice,
//                tickStream.lastVolume,
//                DealType.getByCode(dealTypeCode),
//                toDateTime(tickStream.lastMillis * 10000))
//        deal.orderId = tickStream.lastOrderId
//        deal.openInterest = tickStream.lastOpenInterest
//        log.debug("Get following tick = $deal")
        val security = Security("USDRUB", "USDRUB", 123, 0.01)
        val tick = TickDTO(0.0, 100, TickType.ASK, ZonedDateTime.now(), security)
        return tick
    }

    override fun save(tickDTO: TickDTO): TickDTO {
        val tick = tickMapper.to(tickDTO)
        log.info("Save tcik = {}", tick)
//        ticksRepository.save(tick)
        return tickDTO
    }
}