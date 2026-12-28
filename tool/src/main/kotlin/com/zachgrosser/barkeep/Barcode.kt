package com.zachgrosser.barkeep

// The barcodes on bottles: UPC-A (12 digits), EAN-13 or EAN-8.
object Barcode {

    fun normalize(input: String): String? {
        val digits = input.filter { it.isDigit() }
        if (digits.length != input.count { it.isLetterOrDigit() }) return null
        return digits.takeIf { it.length in setOf(8, 12, 13) && hasValidCheckDigit(it) }
    }

    // Scanners report a UPC-A either as 12 digits or as 13 with a leading 0.
    fun variants(code: String): List<String> = when {
        code.length == 12 -> listOf(code, "0$code")
        code.length == 13 && code.startsWith("0") -> listOf(code, code.drop(1))
        else -> listOf(code)
    }

    // Weights 3 and 1 from the right, the same for every length.
    private fun hasValidCheckDigit(digits: String): Boolean {
        val sum = digits.dropLast(1).reversed().mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 3 else 1 }.sum()
        return (10 - sum % 10) % 10 == digits.last() - '0'
    }
}
