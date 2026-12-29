package com.zachgrosser.barkeep

import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.roundToInt

// Volumes and prices are saved as plain numbers. Text without a number we understand is kept as
// it is, so nothing anyone typed gets lost.

private val VOLUME = Regex("^\\W*(\\d+(?:[.,]\\d+)?)\\s*(ml|cl|dl|fl\\.? ?oz|oz|liters?|litres?|ltr|l|g)?\\b\\.?\\W*$", RegexOption.IGNORE_CASE)

// "75cl", "0.75 L" and "750 ml" are all 750.
fun parseVolume(text: String): String {
    val (number, unit) = VOLUME.find(text)?.destructured ?: return text.trim()
    val value = number.replace(',', '.').toDouble()
    val ml = when (unit.lowercase().take(1)) {
        "c" -> value * 10
        "d" -> value * 100
        "l" -> value * 1000
        // To the nearest 5, since 25.4 fl oz is a 750 ml bottle.
        "f", "o" -> (value * 29.5735 / 5).roundToInt() * 5.0
        // Nobody has a 1 ml bottle, so that's a liter.
        "" -> if (value < 10) value * 1000 else value
        else -> value
    }
    return ml.roundToInt().toString()
}

fun showVolume(volume: String): String = if (volume.toIntOrNull() != null) "$volume ml" else volume

private val PRICE = Regex("^[^\\p{L}\\d]*(?:\\p{L}{1,3}[^\\p{L}\\d]*)?(\\d[\\d.,' ]*)(?:[^\\p{L}\\d]*\\p{L}{0,3}[^\\p{L}\\d]*)$")

// "$89.99", "90 EUR" and "1.234,50 €" without the currency.
fun parsePrice(text: String): String {
    val number = PRICE.find(text.trim())?.groupValues?.get(1)?.trimEnd('.', ',', '\'', ' ') ?: return text.trim()
    val cents = Regex("[.,](\\d{1,2})$").find(number)
    val whole = number.removeSuffix(cents?.value.orEmpty()).filter(Char::isDigit)
    val rest = cents?.groupValues?.get(1)?.padEnd(2, '0')?.takeIf { it != "00" }
    return if (rest == null) whole else "$whole.$rest"
}

// The currency of the region the phone is set to. That's a plain setting, not its location, so it
// needs no permission.
fun phoneCurrency(locale: Locale = Locale.getDefault()): String =
    runCatching { Currency.getInstance(locale)?.currencyCode }.getOrNull() ?: "USD"

val CURRENCIES = listOf(
    "USD", "EUR", "GBP", "CAD", "AUD", "NZD", "JPY", "CHF", "SEK", "NOK", "DKK", "ISK", "PLN", "CZK", "HUF", "RON", "MXN",
    "BRL", "ARS", "CLP", "COP", "INR", "CNY", "HKD", "TWD", "KRW", "SGD", "THB", "ILS", "AED", "ZAR", "TRY",
)

fun currencyName(code: String): String = runCatching { Currency.getInstance(code).getDisplayName(Locale.US) }.getOrDefault(code)

fun showPrice(price: String, currency: String): String {
    val value = price.toDoubleOrNull() ?: return price
    val format = NumberFormat.getCurrencyInstance()
    runCatching { format.currency = Currency.getInstance(currency.ifEmpty { phoneCurrency() }) }
    val digits = if (value % 1.0 == 0.0) 0 else 2
    format.minimumFractionDigits = digits
    format.maximumFractionDigits = digits
    return format.format(value)
}

// The sign on its own, for next to the number while it's typed.
fun currencySign(currency: String): String =
    runCatching { Currency.getInstance(currency.ifEmpty { phoneCurrency() }).symbol }.getOrDefault("")
