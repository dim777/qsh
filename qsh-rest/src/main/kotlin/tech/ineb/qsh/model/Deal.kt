package tech.ineb.qsh.model

import java.time.LocalDateTime

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
class Deal(private val id: Long,
           private val price: Int,
           private val volume: Int,
           private val type: DealType,
           private val dateTime: LocalDateTime) : MarketData {
    var orderId: Long = 0
    var openInterest: Int = 0

    override fun toString(): String {
        return "Deal(dateTime=$dateTime, id=$id, orderId=$orderId, type=$type, price=$price, volume=$volume, openInterest=$openInterest)"
    }
}