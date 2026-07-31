package tech.ineb.qsh.handlers.files

import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.BodyInserters.fromValue
import org.springframework.web.reactive.function.server.ServerRequest
import org.springframework.web.reactive.function.server.ServerResponse
import reactor.core.publisher.Mono
import tech.ineb.qsh.handlers.UploadStatus
import tech.ineb.qsh.model.QshFile
import tech.ineb.qsh.services.FileService

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@Component
class QshFilesHandler(private val fileService: FileService) {
    //todo: just sample code
    fun getAllDevices(request: ServerRequest): Mono<ServerResponse> =
        ServerResponse.ok().body(fromValue(arrayOf("lamp", "tv")))

    fun addQshFileToProcess(request: ServerRequest): Mono<ServerResponse> {
        return request.bodyToMono(QshFile::class.java).flatMap {
            val result = UploadStatus(fileService.read(it))
            ServerResponse
                .ok()
                .bodyValue(result)
        }
    }
}