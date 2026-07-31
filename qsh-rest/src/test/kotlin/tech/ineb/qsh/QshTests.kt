package tech.ineb.qsh

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.function.Executable

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
class QshTests {
    @Test
    fun `Dividing by zero should throw the DivideByZeroException`() {
//        val exception = Assertions.assertThrows(DivideByZeroException::class.java) {
//            calculator.divide(5, 0)
//        }
//
//        Assertions.assertEquals(5, exception.numerator)
    }

    fun `The square of a number should be equal to that number multiplied in itself`() {
        Assertions.assertAll(
//                Executable { Assertions.assertEquals(1, calculator.square(1)) },
//                Executable { Assertions.assertEquals(4, calculator.square(2)) },
//                Executable { Assertions.assertEquals(9, calculator.square(3)) }
        )
    }
}