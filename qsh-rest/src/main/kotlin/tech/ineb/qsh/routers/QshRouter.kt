package tech.ineb.qsh.routers

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.web.reactive.function.server.router
import tech.ineb.qsh.qsh.QshHandler

/**
 * QSH REST routes: ingest a day of market data from the QScalp mirror into
 * Postgres, then page it back per stream for backtesting.
 *
 * @author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@Configuration
class QshRouter(private val handler: QshHandler) {
    @Bean
    fun route() = router {
        "/qsh".nest {
            accept(APPLICATION_JSON).nest {
                POST("/ingest", handler::ingest)          // {date, securities[], streams?}
            }
            GET("/meta", handler::meta)                    // ?security&date&stream → count/min/max ts
            GET("/quotes", handler::quotes)                // ?security&date&page&size
            GET("/deals", handler::deals)
            GET("/auxinfo", handler::auxinfo)
        }
    }
}
