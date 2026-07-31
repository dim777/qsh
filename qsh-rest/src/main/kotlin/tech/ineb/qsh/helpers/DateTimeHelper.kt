package tech.ineb.qsh.helpers

import tech.ineb.qsh.helpers.BinaryOpsHelper.Companion.toLong
import java.io.InputStream
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
class DateTimeHelper {
    companion object {
        /**
         * Convert to dateTime
         */
        @JvmStatic
        fun toDateTime(bytes: Long): LocalDateTime {
            val time = LocalDateTime.of(0, 1, 1, 0, 0)
            return time.plus(bytes / 10, ChronoUnit.MICROS)
        }

        /**
         * Convert to dateTime
         */
        @JvmStatic
        fun toDateTime(inputStream: InputStream): LocalDateTime {
            val time = LocalDateTime.of(0, 1, 1, 0, 0)
            return time.plus(toLong(inputStream) / 10, ChronoUnit.MICROS)
        }
    }
}