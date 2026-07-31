package tech.ineb.qsh

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

/**
 * This class maintains ...
 * @author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@SpringBootApplication
class QshApp {
    fun main(args: Array<String>) {
        runApplication<QshApp>(*args)
    }
}