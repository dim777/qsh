package tech.ineb.qsh.model

class MarketOrder(
    var price: Int,
    var volume: Int,
    var quoteType: QuoteType
) : MarketData