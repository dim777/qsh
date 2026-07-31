package tech.ineb.qsh.services

import tech.ineb.qsh.model.QshFile
import tech.ineb.qsh.model.Security
import java.io.InputStream

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
interface FileService {
    fun read(file: QshFile): Int

    fun readString(inputStream: InputStream): String {
        val c = inputStream.read()
        val cache = ByteArray(c)
        inputStream.read(cache, 0, c)
        return String(cache)
    }

    fun readSecurity(inputStream: InputStream): Security {
        val list = readString(inputStream).split(':')
        return Security(list[1], list[2], list[3].toInt(), list[4].toDouble())
    }
}