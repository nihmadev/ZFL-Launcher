package com.zfl.launcher.data

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Pure, deterministic arithmetic expression evaluator for Spotlight search.
 *
 * Uses [BigDecimal] with [MathContext.DECIMAL64] guard precision so common decimal operations
 * (such as `0.1 + 0.2`) do not suffer from binary floating-point artifacts.
 *
 * Supported syntax:
 * - Binary operators: `+`, `-` (`−`), `*` (`×`), `/` (`÷`), `^` (right-associative power)
 * - Postfix percentage operator: `%` (`x%` = `x / 100`, e.g. `50%` = `0.5`, `1450 * 85%` = `1232.5`)
 * - Unary `+` and `-` (`−`)
 * - Parentheses `(` `)`
 * - Decimal separator `.` or `,`
 *
 * Bare numbers without any calculation operator (for example `"123"`, `"-42"`, or `"(123)"`)
 * return `null` so Spotlight does not show a redundant `= 123` card.
 */
object MathEvaluator {
    private val EVAL_CONTEXT: MathContext = MathContext.DECIMAL64
    private val DISPLAY_CONTEXT: MathContext = MathContext(12, RoundingMode.HALF_UP)
    private val HUNDRED: BigDecimal = BigDecimal(100)
    private val SCIENTIFIC_HIGH: BigDecimal = BigDecimal("1e12")
    private val SCIENTIFIC_LOW: BigDecimal = BigDecimal("1e-8")

    private const val MAX_EXPRESSION_LENGTH = 128
    private const val MAX_NUMBER_CHARS = 32
    private const val MAX_EXPONENT = 1000
    private const val MAX_MAGNITUDE = 400

    /**
     * Evaluates [expression] and returns a formatted decimal result, or `null` when the input
     * is empty, syntactically invalid, overflows, divides by zero, or contains no operation.
     */
    fun evaluate(expression: String): String? {
        val trimmed = expression.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_EXPRESSION_LENGTH) return null
        return try {
            val parser = Parser(trimmed)
            val result = parser.parse() ?: return null
            formatResult(result)
        } catch (_: EvalAbort) {
            null
        } catch (_: ArithmeticException) {
            null
        }
    }

    private fun formatResult(value: BigDecimal): String? {
        val rounded = value.round(DISPLAY_CONTEXT)
        if (rounded.compareTo(BigDecimal.ZERO) == 0) return "0"
        val magnitude = rounded.precision() - rounded.scale()
        if (abs(magnitude) > MAX_MAGNITUDE) return null
        val stripped = rounded.stripTrailingZeros()
        val absValue = stripped.abs()
        return if (absValue >= SCIENTIFIC_HIGH || absValue < SCIENTIFIC_LOW) {
            stripped.toString()
        } else {
            stripped.toPlainString()
        }
    }

    private class EvalAbort : RuntimeException()

    private class Parser(private val input: String) {
        private var pos: Int = 0
        private var hasOperation: Boolean = false

        fun parse(): BigDecimal? {
            val value = parseExpression()
            skipWhitespace()
            if (pos != input.length || !hasOperation) return null
            return value
        }

        private fun parseExpression(): BigDecimal {
            var left = parseTerm()
            while (true) {
                skipWhitespace()
                val op = peek()
                if (op == '+' || op == '-' || op == '\u2212') {
                    pos++
                    hasOperation = true
                    val right = parseTerm()
                    left = if (op == '+') {
                        left.add(right, EVAL_CONTEXT)
                    } else {
                        left.subtract(right, EVAL_CONTEXT)
                    }
                } else {
                    return left
                }
            }
        }

        private fun parseTerm(): BigDecimal {
            var left = parseUnary()
            while (true) {
                skipWhitespace()
                val op = peek()
                if (op == '*' || op == '\u00D7' || op == '/' || op == '\u00F7') {
                    pos++
                    hasOperation = true
                    val right = parseUnary()
                    left = if (op == '*' || op == '\u00D7') {
                        left.multiply(right, EVAL_CONTEXT)
                    } else {
                        if (right.compareTo(BigDecimal.ZERO) == 0) throw EvalAbort()
                        left.divide(right, EVAL_CONTEXT)
                    }
                } else {
                    return left
                }
            }
        }

        private fun parseUnary(): BigDecimal {
            skipWhitespace()
            val ch = peek()
            return when (ch) {
                '+' -> {
                    pos++
                    parseUnary()
                }
                '-', '\u2212' -> {
                    pos++
                    parseUnary().negate(EVAL_CONTEXT)
                }
                else -> parsePower()
            }
        }

        private fun parsePower(): BigDecimal {
            val base = parsePostfix()
            skipWhitespace()
            if (peek() == '^') {
                pos++
                hasOperation = true
                // Right-associative: 2^3^2 == 2^(3^2), and 2^-2 == 0.25.
                val exponent = parseUnary()
                return pow(base, exponent)
            }
            return base
        }

        private fun parsePostfix(): BigDecimal {
            var value = parsePrimary()
            while (true) {
                skipWhitespace()
                if (peek() == '%') {
                    pos++
                    hasOperation = true
                    value = value.divide(HUNDRED, EVAL_CONTEXT)
                } else {
                    return value
                }
            }
        }

        private fun parsePrimary(): BigDecimal {
            skipWhitespace()
            if (peek() == '(') {
                pos++
                val inner = parseExpression()
                skipWhitespace()
                if (peek() != ')') throw EvalAbort()
                pos++
                return inner
            }
            return parseNumber()
        }

        private fun parseNumber(): BigDecimal {
            val start = pos
            var hasDigit = false
            var hasSeparator = false
            val normalized = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos]
                when {
                    ch in '0'..'9' -> {
                        hasDigit = true
                        normalized.append(ch)
                        pos++
                    }
                    (ch == '.' || ch == ',') && !hasSeparator -> {
                        hasSeparator = true
                        normalized.append('.')
                        pos++
                    }
                    else -> break
                }
                if (pos - start > MAX_NUMBER_CHARS) throw EvalAbort()
            }
            if (!hasDigit) throw EvalAbort()
            val text = if (normalized.startsWith(".")) "0$normalized" else normalized.toString()
            return BigDecimal(text)
        }

        private fun pow(base: BigDecimal, exponent: BigDecimal): BigDecimal {
            val strippedExp = exponent.stripTrailingZeros()
            if (strippedExp.abs() > BigDecimal(MAX_EXPONENT)) throw EvalAbort()
            if (strippedExp.scale() <= 0) {
                val expInt = try {
                    strippedExp.intValueExact()
                } catch (_: ArithmeticException) {
                    throw EvalAbort()
                }
                if (base.compareTo(BigDecimal.ZERO) == 0 && expInt < 0) throw EvalAbort()
                return base.pow(expInt, EVAL_CONTEXT)
            }
            if (base < BigDecimal.ZERO) throw EvalAbort()
            val result = Math.pow(base.toDouble(), strippedExp.toDouble())
            if (!result.isFinite()) throw EvalAbort()
            return BigDecimal.valueOf(result).round(EVAL_CONTEXT)
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        private fun peek(): Char = if (pos < input.length) input[pos] else '\u0000'
    }
}
