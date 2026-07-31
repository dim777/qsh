package tech.ineb.qsh.services

import tech.ineb.qsh.model.Quote
import tech.ineb.qsh.model.Quotes
import tech.ineb.qsh.stream.QuotesStream
import java.io.InputStream

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
interface QuotesService {
    /**
     * Process quote from quote stream
     */
    fun process(inputStream: InputStream, quotesStream: QuotesStream): Quotes
}