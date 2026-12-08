package com.zfl.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MathEvaluatorTest {

    @Test
    fun basicArithmeticAndUnicodeOperators() {
        assertEquals("7", MathEvaluator.evaluate("3 + 4"))
        assertEquals("5", MathEvaluator.evaluate("9 - 4"))
        assertEquals("5", MathEvaluator.evaluate("9 \u2212 4"))
        assertEquals("42", MathEvaluator.evaluate("6 * 7"))
        assertEquals("42", MathEvaluator.evaluate("6 \u00D7 7"))
        assertEquals("4.5", MathEvaluator.evaluate("9 / 2"))
        assertEquals("4.5", MathEvaluator.evaluate("9 \u00F7 2"))
    }

    @Test
    fun precedenceParenthesesAndUnaryMinus() {
        assertEquals("14", MathEvaluator.evaluate("2 + 3 * 4"))
        assertEquals("20", MathEvaluator.evaluate("(2 + 3) * 4"))
        assertEquals("77.5", MathEvaluator.evaluate("(120 + 35) / 2"))
        assertEquals("5", MathEvaluator.evaluate("-5 + 10"))
        assertEquals("-6", MathEvaluator.evaluate("2 * -3"))
        assertEquals("-5", MathEvaluator.evaluate("-(2 + 3)"))
    }

    @Test
    fun percentagePostfixSemantics() {
        assertEquals("0.5", MathEvaluator.evaluate("50%"))
        assertEquals("1232.5", MathEvaluator.evaluate("1450 * 85%"))
        assertEquals("0.005", MathEvaluator.evaluate("50%%"))
        assertEquals("-0.25", MathEvaluator.evaluate("-25%"))
    }

    @Test
    fun powerRightAssociativityAndUnaryBinding() {
        assertEquals("8", MathEvaluator.evaluate("2^3"))
        assertEquals("512", MathEvaluator.evaluate("2^3^2"))
        assertEquals("-4", MathEvaluator.evaluate("-2^2"))
        assertEquals("4", MathEvaluator.evaluate("(-2)^2"))
        assertEquals("0.25", MathEvaluator.evaluate("2^-2"))
        assertEquals("3", MathEvaluator.evaluate("9^0.5"))
        assertEquals("1", MathEvaluator.evaluate("0^0"))
    }

    @Test
    fun decimalCommaDotAndPrecisionFormatting() {
        assertEquals("0.3", MathEvaluator.evaluate("0.1 + 0.2"))
        assertEquals("0.3", MathEvaluator.evaluate("0,1 + 0,2"))
        assertEquals("1232.5", MathEvaluator.evaluate("1450 * 0.85"))
        assertEquals("1", MathEvaluator.evaluate(".5 + ,5"))
        assertEquals("1", MathEvaluator.evaluate("1 / 3 * 3"))
        assertEquals("333.333333333", MathEvaluator.evaluate("1000 / 3"))
        assertEquals("0", MathEvaluator.evaluate("1.5 - 1.5"))
    }

    @Test
    fun divisionByZeroAndInvalidInputsReturnNull() {
        assertNull(MathEvaluator.evaluate(""))
        assertNull(MathEvaluator.evaluate("   "))
        assertNull(MathEvaluator.evaluate("123"))
        assertNull(MathEvaluator.evaluate("-123"))
        assertNull(MathEvaluator.evaluate("(123)"))
        assertNull(MathEvaluator.evaluate("10 / 0"))
        assertNull(MathEvaluator.evaluate("5 / (2 - 2)"))
        assertNull(MathEvaluator.evaluate("0^-1"))
        assertNull(MathEvaluator.evaluate("(-4)^0.5"))
        assertNull(MathEvaluator.evaluate("2++"))
        assertNull(MathEvaluator.evaluate("2+"))
        assertNull(MathEvaluator.evaluate("(1+2"))
        assertNull(MathEvaluator.evaluate("1+2)"))
        assertNull(MathEvaluator.evaluate("."))
        assertNull(MathEvaluator.evaluate("1+2abc"))
    }

    @Test
    fun exponentOverflowReturnsNull() {
        assertNull(MathEvaluator.evaluate("2^1001"))
        assertNull(MathEvaluator.evaluate("10^10000"))
        assertNull(MathEvaluator.evaluate("2^-1001"))
        assertNull(MathEvaluator.evaluate("1+".repeat(70) + "1"))
    }
}
