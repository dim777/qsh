package tech.ineb.qsh.model

import java.time.ZonedDateTime

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
data class TickDTO(private val price: Double,
                   private val volume: Int,
                   private val type: TickType,
                   private val dt: ZonedDateTime,
                   private val security: Security) : MarketData