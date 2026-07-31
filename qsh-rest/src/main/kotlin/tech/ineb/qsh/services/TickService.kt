package tech.ineb.qsh.services

import tech.ineb.qsh.model.Quote
import tech.ineb.qsh.model.TickDTO
import tech.ineb.qsh.stream.TickStream
import java.io.InputStream

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
interface TickService {
    /**
     * Process quote from quote stream
     */
    fun process(inputStream: InputStream, tickStream: TickStream): TickDTO

    fun save(tick: TickDTO): TickDTO
}