package tech.ineb.qsh.services

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tech.ineb.qsh.model.MarketData
import tech.ineb.qsh.model.Quotes
import tech.ineb.qsh.stream.StreamHandler

internal class QuotesQshServiceTest {
    lateinit var quotesService: QuotesService

    @BeforeEach
    fun init() {
        quotesService = QuotesQshService()
    }

    @Test
    fun `given quotes when get quotes then return correct market orders`() {
        val quotes = Quotes()
        quotes[10] = 100

        val marketOrders = quotes.getQuotes()

        Assertions.assertEquals(1, marketOrders.size)
    }
}