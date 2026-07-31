package tech.ineb.qsh.model

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
enum class DealType(private val value: Int) {
    UNKNOWN(0x00), BUY(0x01), SELL(0x02);

    companion object {
        @JvmStatic
        fun getByCode(value: Int): DealType =
                values().find { v -> v.value == value } ?: UNKNOWN
    }
}