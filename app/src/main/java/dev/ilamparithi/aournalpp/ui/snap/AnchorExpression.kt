package dev.ilamparithi.aournalpp.ui.snap

/**
 * Compiled immutable AST for a normalized snap-layout anchor expression (`0.0..1.0`).
 *
 * Evaluated purely against live divider ratios with zero string parsing or allocations
 * during drags, resizes, or icon rendering.
 */
sealed interface AnchorExpr {
    fun eval(ratios: Map<String, Float>): Float
    fun referencedDividers(): Set<String>

    data class Literal(val value: Float) : AnchorExpr {
        override fun eval(ratios: Map<String, Float>): Float = value
        override fun referencedDividers(): Set<String> = emptySet()
    }

    data class DividerRef(val id: String) : AnchorExpr {
        override fun eval(ratios: Map<String, Float>): Float = ratios[id] ?: 0.5f
        override fun referencedDividers(): Set<String> = setOf(id)
    }

    data class Add(val left: AnchorExpr, val right: AnchorExpr) : AnchorExpr {
        override fun eval(ratios: Map<String, Float>): Float =
            left.eval(ratios) + right.eval(ratios)
        override fun referencedDividers(): Set<String> =
            left.referencedDividers() + right.referencedDividers()
    }

    data class Sub(val left: AnchorExpr, val right: AnchorExpr) : AnchorExpr {
        override fun eval(ratios: Map<String, Float>): Float =
            left.eval(ratios) - right.eval(ratios)
        override fun referencedDividers(): Set<String> =
            left.referencedDividers() + right.referencedDividers()
    }

    data class Min(val left: AnchorExpr, val right: AnchorExpr) : AnchorExpr {
        override fun eval(ratios: Map<String, Float>): Float =
            minOf(left.eval(ratios), right.eval(ratios))
        override fun referencedDividers(): Set<String> =
            left.referencedDividers() + right.referencedDividers()
    }

    data class Max(val left: AnchorExpr, val right: AnchorExpr) : AnchorExpr {
        override fun eval(ratios: Map<String, Float>): Float =
            maxOf(left.eval(ratios), right.eval(ratios))
        override fun referencedDividers(): Set<String> =
            left.referencedDividers() + right.referencedDividers()
    }
}

/**
 * Recursive-descent parser for normalized snap-layout anchor expressions.
 *
 * Grammar:
 * ```
 * expr   := term (('+' | '-') term)*
 * term   := NUMBER | IDENT | 'min(' expr ',' expr ')' | 'max(' expr ',' expr ')' | '(' expr ')'
 * ```
 *
 * Supports nested expressions like `min(1.0 - v1, h1)` and chained arithmetic `v1 + 0.1 - 0.05`.
 */
object AnchorExpressionParser {
    private const val MAX_EXPR_LENGTH = 256
    private const val MAX_DEPTH = 16

    fun parse(raw: String): Result<AnchorExpr> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Anchor expression is empty"))
        }
        if (trimmed.length > MAX_EXPR_LENGTH) {
            return Result.failure(IllegalArgumentException("Anchor expression exceeds max length ($MAX_EXPR_LENGTH)"))
        }
        return runCatching {
            val parser = Parser(trimmed)
            val expr = parser.parseExpr(depth = 0)
            parser.skipWhitespace()
            if (!parser.isAtEnd()) {
                throw IllegalArgumentException(
                    "Unexpected token '${parser.peek()}' at index ${parser.pos} in '$trimmed'"
                )
            }
            expr
        }
    }

    private class Parser(private val input: String) {
        var pos: Int = 0

        fun isAtEnd(): Boolean = pos >= input.length
        fun peek(): Char = input[pos]

        fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) {
                pos++
            }
        }

        fun parseExpr(depth: Int): AnchorExpr {
            if (depth > MAX_DEPTH) {
                throw IllegalArgumentException("Anchor expression nesting exceeds max depth ($MAX_DEPTH)")
            }
            var left = parseTerm(depth + 1)
            while (true) {
                skipWhitespace()
                if (isAtEnd()) break
                val ch = peek()
                if (ch == '+') {
                    pos++
                    val right = parseTerm(depth + 1)
                    left = AnchorExpr.Add(left, right)
                } else if (ch == '-') {
                    pos++
                    val right = parseTerm(depth + 1)
                    left = AnchorExpr.Sub(left, right)
                } else {
                    break
                }
            }
            return left
        }

        private fun parseTerm(depth: Int): AnchorExpr {
            if (depth > MAX_DEPTH) {
                throw IllegalArgumentException("Anchor expression nesting exceeds max depth ($MAX_DEPTH)")
            }
            skipWhitespace()
            if (isAtEnd()) {
                throw IllegalArgumentException("Unexpected end of expression '$input'")
            }

            val ch = peek()
            return when {
                ch == '(' -> {
                    pos++
                    val inner = parseExpr(depth + 1)
                    skipWhitespace()
                    if (isAtEnd() || peek() != ')') {
                        throw IllegalArgumentException("Missing closing ')' at index $pos in '$input'")
                    }
                    pos++
                    inner
                }
                ch.isDigit() || ch == '.' -> parseNumber()
                ch.isLetter() || ch == '_' -> parseIdentifierOrCall(depth)
                else -> throw IllegalArgumentException(
                    "Unexpected character '$ch' at index $pos in '$input'"
                )
            }
        }

        private fun parseNumber(): AnchorExpr.Literal {
            val start = pos
            var seenDot = false
            while (!isAtEnd()) {
                val c = peek()
                if (c.isDigit()) {
                    pos++
                } else if (c == '.' && !seenDot) {
                    seenDot = true
                    pos++
                } else {
                    break
                }
            }
            val token = input.substring(start, pos)
            val value = token.toFloatOrNull()
                ?: throw IllegalArgumentException("Invalid number '$token' in '$input'")
            if (!value.isFinite()) {
                throw IllegalArgumentException("Non-finite number '$token' in '$input'")
            }
            return AnchorExpr.Literal(value)
        }

        private fun parseIdentifierOrCall(depth: Int): AnchorExpr {
            val start = pos
            while (!isAtEnd()) {
                val c = peek()
                if (c.isLetterOrDigit() || c == '_') {
                    pos++
                } else {
                    break
                }
            }
            val ident = input.substring(start, pos)
            skipWhitespace()
            if (!isAtEnd() && peek() == '(') {
                if (ident != "min" && ident != "max") {
                    throw IllegalArgumentException("Unknown function '$ident' in '$input'")
                }
                pos++ // consume '('
                val first = parseExpr(depth + 1)
                skipWhitespace()
                if (isAtEnd() || peek() != ',') {
                    throw IllegalArgumentException("Expected ',' in $ident() at index $pos in '$input'")
                }
                pos++ // consume ','
                val second = parseExpr(depth + 1)
                skipWhitespace()
                if (isAtEnd() || peek() != ')') {
                    throw IllegalArgumentException("Expected ')' in $ident() at index $pos in '$input'")
                }
                pos++ // consume ')'
                return if (ident == "min") AnchorExpr.Min(first, second) else AnchorExpr.Max(first, second)
            }
            return AnchorExpr.DividerRef(ident)
        }
    }
}
