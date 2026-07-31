package tech.ineb.qsh.model

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
enum class TickType(private val value: Int) {
    UNKNOWN(0x00), FREE(0x01), SPREAD(0x02),
    ASK(0x03), BID(0x04), BEST_ASK(0x05), BEST_BID(0x06);

    companion object {
        @JvmStatic
        fun getByCode(value: Int): TickType =
                TickType.values().find { v -> v.value == value } ?: UNKNOWN
    }
}