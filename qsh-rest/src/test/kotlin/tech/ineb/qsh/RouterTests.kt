package tech.ineb.qsh

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.core.io.ClassPathResource
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.web.reactive.function.BodyInserters
import tech.ineb.qsh.handlers.files.QshFilesHandler
import tech.ineb.qsh.model.MarketData
import tech.ineb.qsh.model.QshFile
import tech.ineb.qsh.routers.QshRouter
import tech.ineb.qsh.services.*
import tech.ineb.qsh.stream.DealStream
import tech.ineb.qsh.stream.QuotesStream
import tech.ineb.qsh.stream.StreamHandler
import java.time.Duration

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RouterTests {
    lateinit var client: WebTestClient

    private val dealService: DealService = QshDealService()
    private val quotesService: QuotesService = QuotesQshService()

    private val dealStream: StreamHandler<MarketData> = DealStream(dealService)
    private val quotesStream: StreamHandler<MarketData> = QuotesStream(quotesService)
    private lateinit var fileService: FileService

    @BeforeAll
    fun init() {
        val streamHandlers: Map<String, StreamHandler<MarketData>> = mapOf(
            "dealStream" to dealStream, "quotesStream" to quotesStream
        )
        fileService = CommonFilesService(streamHandlers)
        val filesHandler = QshFilesHandler(fileService)
        this.client = WebTestClient
            .bindToRouterFunction(QshRouter(filesHandler).route())
            .configureClient()
            .responseTimeout(Duration.ofMillis(30000))
            .build()
    }

    @Test
    fun `when request to route then status should be ok`() {
        val qshFile = ClassPathResource("files/AFLT-3.19.2019-03-12.OrdLog.qsh").file
        assertTrue(qshFile.exists())

        val request = QshFile(qshFile.invariantSeparatorsPath)

        client.post()
            .uri("/files/upload/qsh")
            .contentType(APPLICATION_JSON)
            .body(BodyInserters.fromValue(request))
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.size").isNotEmpty
    }

    @Test
    fun `when upload qshFile of deals type then it should be processed fine`() {
        val qshFile = ClassPathResource("files/AFKS.2020-02-18.Deals.qsh").file
        assertTrue(qshFile.exists())

        val request = QshFile(qshFile.invariantSeparatorsPath)

        client.post()
            .uri("/files/upload/qsh")
            .contentType(APPLICATION_JSON)
            .body(BodyInserters.fromValue(request))
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.size")
            .isEqualTo(7689)
    }

    @Test
    fun `when upload qshFile of quote type then it should be processed fine`() {
        val qshFile = ClassPathResource("files/AFKS.2020-02-18.Quotes.qsh").file
        assertTrue(qshFile.exists())

        val request = QshFile(qshFile.invariantSeparatorsPath)

        client.post()
            .uri("/files/upload/qsh")
            .contentType(APPLICATION_JSON)
            .body(BodyInserters.fromValue(request))
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.size")
            .isEqualTo(7689)
    }

//    @Test
//    fun whenRequestToRoute_thenStatusShouldBeOk() {
//        client.get()
//                .uri("/files/upload/qsh")
//                .exchange()
//                .expectStatus().isOk
//    }


    @Test
    fun whenRequestToRoute_thenBodyShouldContainArray123() {
        client.get()
            .uri("/route")
            .exchange()
            .expectBody()
            .json("[1, 2, 3]")
    }
}