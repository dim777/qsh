package tech.ineb.qsh.services

import tech.ineb.qsh.model.Deal
import tech.ineb.qsh.stream.DealStream
import java.io.InputStream

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
interface DealService {
    /**
     * Process deal from deal stream
     */
    fun process(inputStream: InputStream, dealStream: DealStream): Deal
}