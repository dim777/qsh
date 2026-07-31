package tech.ineb.qsh.model

import tech.ineb.qsh.ex.UnknownQuoteTypeEx

enum class QuoteType(private val value: Int) {
    ASK(0), BID(1), BEST_ASK(2), BEST_BID(3);

    companion object {
        @JvmStatic
        fun getByCode(value: Int): QuoteType =
            values().find { v -> v.value == value }
                ?: throw UnknownQuoteTypeEx("Couldn't find QuoteType by value = $value")
    }
}