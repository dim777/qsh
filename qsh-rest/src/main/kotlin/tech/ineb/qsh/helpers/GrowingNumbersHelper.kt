package tech.ineb.qsh.helpers

import tech.ineb.qsh.ex.EndOfStreamEx
import java.io.InputStream

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
class GrowingNumbersHelper {
    companion object {
        /**
         * Read growing number
         */
        @JvmStatic
        fun readGrowing(lastMillis: Long, localInputStream: InputStream): Long {
            val offset = readULeb128(localInputStream)
            if (offset == 268435455L) {
                return readLeb128(localInputStream) + lastMillis
            }
            return offset + lastMillis
        }

        /**
         * Read uleb128
         */
        @JvmStatic
        fun readULeb128(inputStream: InputStream): Long {
            var value: Long = 0
            var shift = 0

            do {
                val b = inputStream.read()
                if (b == -0x1)
                    throw EndOfStreamEx("invalid ULEB128 sequence")
                value = value or ((b and 0x7f).toLong() shl shift)
                if (b and 0x80 == 0) {
                    return value
                }
                shift += 7
            } while (true)
        }

        /**
         * Read leb128
         */
        @JvmStatic
        fun readLeb128(inputStream: InputStream): Long {
            var value: Long = 0
            var shift = 0

            do {
                val b = inputStream.read()
                if (b == -0x1)
                    throw EndOfStreamEx("invalid LEB128 sequence")
                value = value or ((b and 0x7f).toLong() shl shift)
                shift += 7
                if (b and 0x80 == 0) {
                    if (shift < 8 * 8 && (b and 0x40) != 0)
                        value = value or (-(1L shl shift))
                    return value
                }
            } while (true)
        }
    }
}