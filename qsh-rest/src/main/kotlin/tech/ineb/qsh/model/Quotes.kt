package tech.ineb.qsh.model

import java.util.*


class Quotes : TreeMap<Int, Int>() {
    fun getQuotes(): Array<MarketOrder?> {
        val marketOrders: Array<MarketOrder?> = arrayOfNulls(this.size)
        var idx: Int = -1

        val iterator = this.entries.iterator()

        while (iterator.hasNext()) {
            val entity = iterator.next()

            if (entity.value > 0) {
                idx++
                marketOrders[idx] = MarketOrder(entity.key, entity.value, QuoteType.ASK)
            } else if (entity.value < 0) {
                if (idx >= 0) {
                    marketOrders[idx]?.quoteType = QuoteType.BEST_ASK
                }
                idx++
                marketOrders[idx] = MarketOrder(entity.key, -entity.value, QuoteType.BEST_BID)

                while (iterator.hasNext()) {
                    val e = iterator.next()

                    if (e.value < 0) {
                        idx++
                        marketOrders[idx] = MarketOrder(e.key, -e.value, QuoteType.BID)
                    }
                }
            }
        }
        return marketOrders
    }

//    fun getQuotes(): List<MarketOrder> {
//        var lastEntry: MarketOrder
//
//        val quotes: List<MarketOrder> = listOf()
//        return quotes
//        val marketOrders = this.map { mapToQuote(it) }
//            .map {
//                lastEntry?.quoteType
//            }
//            .return marketOrders
//    }

    private fun mapToQuote(entry: Map.Entry<Int, Int>): MarketOrder {
        val price = entry.key
        val volume = entry.value
        if (volume <= 0) {
            return MarketOrder(price, -1 * volume, QuoteType.BID)
        }
        return MarketOrder(price, volume, QuoteType.ASK)
    }
}