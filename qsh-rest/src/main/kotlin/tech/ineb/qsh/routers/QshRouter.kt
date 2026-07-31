package tech.ineb.qsh.routers

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.MediaType
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.web.reactive.function.BodyInserters.fromValue
import org.springframework.web.reactive.function.server.ServerResponse
import org.springframework.web.reactive.function.server.router
import tech.ineb.qsh.handlers.files.QshFilesHandler

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@Configuration
class QshRouter(private val handler: QshFilesHandler) {
    @Bean
    fun route() = router {
        ("/files").nest {
            GET("/route") {
                val arr = arrayOf(1, 2, 3)
                ServerResponse
                        .ok()
                        .body(fromValue(arr))
            }
            // todo: just sample get code
//            accept(APPLICATION_JSON).nest {
//                (GET("/upload/") or GET("/devices/")).invoke(handler::getAllDevices)
//            }
            (accept(APPLICATION_JSON) and "/upload").nest {
                POST("/qsh", handler::addQshFileToProcess)
            }
        }
        (accept(MediaType.TEXT_HTML) and "/utils").nest {
            GET("/light") { _ -> ServerResponse.ok().body(fromValue(arrayOf(1, 2, 3))) }
            POST("/light") { _ -> ServerResponse.ok().body(fromValue(arrayOf(1, 2, 3))) }
        }
    }
}