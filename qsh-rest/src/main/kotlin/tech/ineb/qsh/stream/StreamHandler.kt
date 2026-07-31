package tech.ineb.qsh.stream

import tech.ineb.qsh.model.MarketData
import java.io.InputStream

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
interface StreamHandler<out T : MarketData> {
    fun apply(inputStream: InputStream): List<T?>
}