package tech.ineb.qsh.helpers

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import tech.ineb.qsh.helpers.GrowingNumbersHelper.Companion.readGrowing
import tech.ineb.qsh.helpers.GrowingNumbersHelper.Companion.readLeb128
import tech.ineb.qsh.helpers.GrowingNumbersHelper.Companion.readULeb128

/**
 * This class maintains ...
 *
 * @author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
internal class GrowingNumbersHelperTest {
    @Test
    fun given0AsInitialMs_WhenTryToReadGrowingByteArr0_ThenReceiveCorrectResult() {
        val stream = byteArrayOf(0x96.toByte(), 0x10.toByte()).inputStream()
        val result = readGrowing(0, stream)
        Assertions.assertEquals(2070, result)
    }

    @Test
    fun given0AsInitialMs_WhenTryToReadGrowingByteArr1_ThenReceiveCorrectResult() {
        val stream = byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7F.toByte(),
                0xC0.toByte(), 0xE3.toByte(), 0xA8.toByte(), 0xCF.toByte(),
                0xB6.toByte(), 0xBE.toByte(), 0xE.toByte()).inputStream()
        val result = readGrowing(0, stream)
        Assertions.assertEquals(63717616792000, result)
    }

    @Test
    fun givenStream_WhenCalculateReadULeb128_ThenReceiveCorrectResult() {
        val stream = byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7F.toByte()).inputStream()
        val result = readULeb128(stream)
        Assertions.assertEquals(268435455, result)
    }

    @Test
    fun `givenStream whenCalculateReadULeb128 thenReceiveCorrectResult`() {
        val stream = byteArrayOf(0xC0.toByte(), 0xE3.toByte(), 0xA8.toByte(), 0xCF.toByte(),
                0xB6.toByte(), 0xBE.toByte(), 0xE.toByte()).inputStream()
        val result = readULeb128(stream)
        Assertions.assertEquals(63717616792000, result)
    }

    @Test
    fun `givenStream whenCalculateReadLeb128 thenReceiveCorrect Result`() {
        val stream = byteArrayOf(0x7E.toByte()).inputStream()
        val result = readLeb128(stream)
        Assertions.assertEquals(-2, result)
    }

    @Test
    fun `givenStream whenCalculateReadLeb128 thenReceiveCorrect Result for 0x28`() {
        val stream = byteArrayOf(0x28.toByte()).inputStream()
        val result = readLeb128(stream)
        Assertions.assertEquals(40, result)
    }

    @Test
    fun givenBytesArrayWithMax4BValue_WhenTryToReadGrowing_ThenReceiveCorrectResult() {
        val stream = byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7F.toByte(),
            0xC0.toByte(), 0xE3.toByte(), 0xA8.toByte(), 0xCF.toByte(),
            0xB6.toByte(), 0xBE.toByte(), 0xE.toByte()).inputStream()
        val result = readGrowing(0, stream)
        Assertions.assertEquals(63717616792000, result)
    }
}