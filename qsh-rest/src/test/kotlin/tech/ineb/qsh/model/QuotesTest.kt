package tech.ineb.qsh.model

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import tech.ineb.qsh.helpers.GrowingNumbersHelper

internal class QuotesTest {
    @Test
    fun `given quotes when get quotes then return correct market orders`() {
        val quotes = Quotes()
        quotes[19510] = 2
        quotes[19500] = 5
        quotes[19499] = 1
        quotes[19495] = 290
        quotes[19477] = 25
        quotes[19474] = 1
        quotes[19473] = 1
        quotes[19459] = 290
        quotes[19362] = 1
        quotes[19745] = -1
        quotes[19320] = -1
        //duplicate
        quotes[19320] = -1
        quotes[19300] = -10
        quotes[19000] = -72
        quotes[19200] = -20

        val marketOrders = quotes.getQuotes()

        Assertions.assertEquals(14, marketOrders.size)
    }
}