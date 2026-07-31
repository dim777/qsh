package tech.ineb.qsh.model

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
enum class DealFlags(private val value: Int) {
    TYPE(0x03),
    DATE_TIME(0x04),
    ID(0x08),
    ORDER_ID(0x10),
    PRICE(0x20),
    VOLUME(0x40),
    OPEN_INTEREST(0x80),
    NONE(0);

    fun getValue(): Int {
        return value
    }
}