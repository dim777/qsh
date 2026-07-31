package tech.ineb.qsh

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import tech.ineb.qsh.model.MarketData
import tech.ineb.qsh.stream.StreamHandler

@SpringBootTest
class QshApplicationTests {
    @Autowired
    lateinit var streamHandlers: Map<String, StreamHandler<MarketData>>

    @Test
    fun contextLoads() {
        Assertions.assertEquals(3, streamHandlers.size)
    }
}
