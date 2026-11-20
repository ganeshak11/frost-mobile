package org.frost.launcher.spotlight

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.*

/** Calculator: + - * / % ^, brackets, pi, e and sqrt sin cos tan asin acos atan ln log abs exp floor ceil round. */
object Calc {
    /** "= 1250 * 1.18", or anything that is clearly a sum ("12*3", "(4+5)/2"). */
    fun expression(q: String): String? {
        val t = q.trim()
        if (t.startsWith("=")) return t.drop(1).trim().ifEmpty { null }
        val ok = t.any { it.isDigit() } && t.any { it in "+-*/^%×÷" } &&
            t.all { it.isLetterOrDigit() || it in " +-*/^%().,×÷" } && !t.first().isLetter()
        return if (ok) t else null
    }

    fun eval(src: String): Double? = runCatching { P(src.replace(",", "")).parse() }.getOrNull()?.takeIf { it.isFinite() }

    fun format(v: Double): String =
        if (v == floor(v) && abs(v) < 1e15) v.toLong().toString()
        else BigDecimal(v).round(MathContext(12)).stripTrailingZeros().toPlainString()

    private class P(val s: String) {
        var i = 0
        fun parse(): Double { val v = expr(); skip(); require(i >= s.length); return v }
        fun skip() { while (i < s.length && s[i] == ' ') i++ }
        fun eat(c: Char): Boolean { skip(); return if (i < s.length && s[i] == c) { i++; true } else false }
        fun expr(): Double {
            var v = term()
            while (true) v = when { eat('+') -> v + term(); eat('-') -> v - term(); else -> return v }
        }
        fun term(): Double {
            var v = factor()
            while (true) v = when {
                eat('*') || eat('×') -> v * factor()
                eat('/') || eat('÷') -> v / factor()
                eat('%') -> v % factor()
                else -> return v
            }
        }
        fun factor(): Double {
            if (eat('-')) return -factor()
            if (eat('+')) return factor()
            val b = atom()
            return if (eat('^')) b.pow(factor()) else b
        }
        fun atom(): Double {
            skip()
            if (eat('(')) { val v = expr(); require(eat(')')); return v }
            val start = i
            if (i < s.length && (s[i].isDigit() || s[i] == '.')) {
                while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                if (i < s.length && (s[i] == 'e' || s[i] == 'E') && i + 1 < s.length && (s[i + 1].isDigit() || s[i + 1] == '-')) {
                    i += 2; while (i < s.length && s[i].isDigit()) i++
                }
                return s.substring(start, i).toDouble()
            }
            while (i < s.length && s[i].isLetter()) i++
            val name = s.substring(start, i).lowercase()
            require(name.isNotEmpty())
            when (name) { "pi", "π" -> return PI; "e" -> return E }
            require(eat('('))
            val a = expr()
            require(eat(')'))
            return when (name) {
                "sqrt" -> sqrt(a); "sin" -> sin(a); "cos" -> cos(a); "tan" -> tan(a)
                "asin" -> asin(a); "acos" -> acos(a); "atan" -> atan(a)
                "ln" -> ln(a); "log" -> log10(a); "abs" -> abs(a); "exp" -> exp(a)
                "floor" -> floor(a); "ceil" -> ceil(a); "round" -> round(a)
                else -> throw IllegalArgumentException(name)
            }
        }
    }
}
