package tech.ineb.qsh.helpers

import java.io.InputStream

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
class BinaryOpsHelper {
    companion object {
        /**
         * Convert to long
         */
        @JvmStatic
        fun toLong(inputStream: InputStream): Long {
            var bytes: Long = 0b00000000_00000000_00000000_00000000_00000000_00000000_00000000_00000000
            bytes = (bytes shl 8) or inputStream.read().toLong()
            bytes = (bytes shl 8) or inputStream.read().toLong()
            bytes = (bytes shl 8) or inputStream.read().toLong()
            bytes = (bytes shl 8) or inputStream.read().toLong()
            bytes = (bytes shl 8) or inputStream.read().toLong()
            bytes = (bytes shl 8) or inputStream.read().toLong()
            bytes = (bytes shl 8) or inputStream.read().toLong()
            bytes = (bytes shl 8) or inputStream.read().toLong()
            return toBigEndian(bytes)
        }

        /**
         * Change byte order
         */
        @JvmStatic
        fun toBigEndian(v: Long): Long {
            val b0: Long = v and 0x00000000000000ff shr 0
            val b1: Long = v and 0x000000000000ff00 shr 8
            val b2: Long = v and 0x0000000000ff0000 shr 16
            val b3: Long = v and 0x00000000ff000000 shr 24
            val b4: Long = v and 0x000000ff00000000 shr 32
            val b5: Long = v and 0x0000ff0000000000 shr 40
            val b6: Long = v and 0x00ff000000000000 shr 48
            val b7: Long = v and -0x100000000000000 shr 56

            return (b0 shl 56 or (b1 shl 48) or (b2 shl 40) or (b3 shl 32) or (b4 shl 24) or (b5 shl 16) or (b6 shl 8) or (b7 shl 0))
        }
    }
}