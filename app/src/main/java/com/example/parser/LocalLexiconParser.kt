package com.example.parser

import com.example.model.MerchantRule
import com.example.model.ParsedExpenseDraft
import com.example.model.SupportedCurrency
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Offline-first, zero-cost on-device parser supporting English, Roman Urdu, Urdu script,
 * and Punjabi number/unit/merchant lexicons, multi-expense splitting, and bank SMS patterns.
 */
object LocalLexiconParser {

    private val urduDigitMap = mapOf(
        '۰' to '0', '۱' to '1', '۲' to '2', '۳' to '3', '۴' to '4',
        '۵' to '5', '۶' to '6', '۷' to '7', '۸' to '8', '۹' to '9',
        '٠' to '0', '١' to '1', '٢' to '2', '٣' to '3', '٤' to '4',
        '٥' to '5', '٦' to '6', '٧' to '7', '٨' to '8', '٩' to '9'
    )

    private val numberWords = mapOf(
        "ek" to 1.0, "ik" to 1.0, "aik" to 1.0, "one" to 1.0,
        "do" to 2.0, "two" to 2.0,
        "teen" to 3.0, "three" to 3.0,
        "chaar" to 4.0, "char" to 4.0, "four" to 4.0,
        "paanch" to 5.0, "panch" to 5.0, "five" to 5.0,
        "chay" to 6.0, "che" to 6.0, "six" to 6.0,
        "saat" to 7.0, "sat" to 7.0, "seven" to 7.0,
        "aath" to 8.0, "ath" to 8.0, "eight" to 8.0,
        "nau" to 9.0, "nine" to 9.0,
        "das" to 10.0, "ten" to 10.0,
        "pandrah" to 15.0, "fifteen" to 15.0,
        "bees" to 20.0, "twenty" to 20.0,
        "pachees" to 25.0, "twentyfive" to 25.0,
        "tees" to 30.0, "thirty" to 30.0,
        "chalees" to 40.0, "forty" to 40.0,
        "pachaas" to 50.0, "pachas" to 50.0, "fifty" to 50.0,
        "saath" to 60.0, "sixty" to 60.0,
        "sattar" to 70.0, "seventy" to 70.0,
        "assi" to 80.0, "eighty" to 80.0,
        "nabbay" to 90.0, "ninety" to 90.0,
        "derh" to 1.5, "daidh" to 1.5,
        "dhai" to 2.5, "dhaai" to 2.5,
        "sawa" to 1.25,
        "paunay" to 0.75,
        "adha" to 0.5, "aadha" to 0.5, "half" to 0.5,
        "سو" to 100.0,
        "ہزار" to 1000.0,
        "لاکھ" to 100_000.0
    )

    private val multipliers = mapOf(
        "sau" to 100.0, "so" to 100.0, "hundred" to 100.0, "سو" to 100.0,
        "hazaar" to 1000.0, "hazar" to 1000.0, "thousand" to 1000.0, "ہزار" to 1000.0,
        "lakh" to 100_000.0, "lac" to 100_000.0, "لاکھ" to 100_000.0,
        "crore" to 10_000_000.0, "karor" to 10_000_000.0
    )

    private val unitWords = setOf(
        "kilo", "kg", "kgs", "seer", "pao", "gram", "grams", "dozen", "darjan",
        "litre", "liter", "liters", "bottle", "bottles", "packet", "packets", "pack",
        "cup", "cups", "plate", "plates"
    )

    private data class LexiconEntry(
        val canonicalMerchant: String,
        val category: String
    )

    private val merchantLexicon: Map<String, LexiconEntry> = mapOf(
        "mcd" to LexiconEntry("McDonald's", "Dining"),
        "mcdonald" to LexiconEntry("McDonald's", "Dining"),
        "mcdonalds" to LexiconEntry("McDonald's", "Dining"),
        "mcdonald's" to LexiconEntry("McDonald's", "Dining"),
        "kfc" to LexiconEntry("KFC", "Dining"),
        "burger" to LexiconEntry("Burger & Fast Food", "Dining"),
        "pizza" to LexiconEntry("Pizza", "Dining"),
        "chai" to LexiconEntry("Chai / Tea", "Dining"),
        "tea" to LexiconEntry("Chai / Tea", "Dining"),
        "coffee" to LexiconEntry("Coffee", "Dining"),
        "biryani" to LexiconEntry("Biryani", "Dining"),
        "karahi" to LexiconEntry("Karahi", "Dining"),
        "nihari" to LexiconEntry("Nihari", "Dining"),
        "haleem" to LexiconEntry("Haleem", "Dining"),
        "samosa" to LexiconEntry("Samosa & Snacks", "Dining"),
        "pakora" to LexiconEntry("Pakora & Snacks", "Dining"),
        "paratha" to LexiconEntry("Paratha", "Dining"),
        "lassi" to LexiconEntry("Lassi", "Dining"),
        "chaat" to LexiconEntry("Chaat", "Dining"),
        "gol gappay" to LexiconEntry("Gol Gappay", "Dining"),
        "foodpanda" to LexiconEntry("Foodpanda", "Dining"),
        "zomato" to LexiconEntry("Zomato", "Dining"),
        "swiggy" to LexiconEntry("Swiggy", "Dining"),
        "dinner" to LexiconEntry("Dinner", "Dining"),
        "lunch" to LexiconEntry("Lunch", "Dining"),
        "soda" to LexiconEntry("Beverages", "Dining"),
        "water" to LexiconEntry("Water & Drinks", "Dining"),
        "paani" to LexiconEntry("Water & Drinks", "Dining"),
        "aloo" to LexiconEntry("Fresh Produce", "Groceries"),
        "pyaaz" to LexiconEntry("Fresh Produce", "Groceries"),
        "tamatar" to LexiconEntry("Fresh Produce", "Groceries"),
        "sabzi" to LexiconEntry("Sabzi / Vegetables", "Groceries"),
        "aata" to LexiconEntry("Aata / Flour", "Groceries"),
        "chawal" to LexiconEntry("Rice & Staples", "Groceries"),
        "daal" to LexiconEntry("Daal & Staples", "Groceries"),
        "cheeni" to LexiconEntry("Sugar & Pantry", "Groceries"),
        "doodh" to LexiconEntry("Dairy & Milk", "Groceries"),
        "milk" to LexiconEntry("Dairy & Milk", "Groceries"),
        "dahi" to LexiconEntry("Dairy & Milk", "Groceries"),
        "anda" to LexiconEntry("Eggs & Dairy", "Groceries"),
        "kelay" to LexiconEntry("Fruit", "Groceries"),
        "grocery" to LexiconEntry("Groceries", "Groceries"),
        "groceries" to LexiconEntry("Groceries", "Groceries"),
        "kirana" to LexiconEntry("Kirana Store", "Groceries"),
        "kiryana" to LexiconEntry("Kiryana Store", "Groceries"),
        "imtiaz" to LexiconEntry("Imtiaz Super Market", "Groceries"),
        "alfatah" to LexiconEntry("Al-Fatah", "Groceries"),
        "carrefour" to LexiconEntry("Carrefour", "Groceries"),
        "careem" to LexiconEntry("Careem", "Transport"),
        "indrive" to LexiconEntry("inDrive", "Transport"),
        "bykea" to LexiconEntry("Bykea", "Transport"),
        "uber" to LexiconEntry("Uber", "Transport"),
        "rickshaw" to LexiconEntry("Rickshaw", "Transport"),
        "taxi" to LexiconEntry("Taxi", "Transport"),
        "petrol" to LexiconEntry("Fuel / Petrol", "Transport"),
        "fuel" to LexiconEntry("Fuel / Petrol", "Transport"),
        "diesel" to LexiconEntry("Fuel / Petrol", "Transport"),
        "bus" to LexiconEntry("Bus Fare", "Transport"),
        "bijli" to LexiconEntry("Electricity Bill", "Bills & Top-ups"),
        "electricity" to LexiconEntry("Electricity Bill", "Bills & Top-ups"),
        "gas" to LexiconEntry("Gas Bill", "Bills & Top-ups"),
        "internet" to LexiconEntry("Internet Bill", "Bills & Top-ups"),
        "wifi" to LexiconEntry("Internet Bill", "Bills & Top-ups"),
        "jazz" to LexiconEntry("Jazz Top-up", "Bills & Top-ups"),
        "zong" to LexiconEntry("Zong Top-up", "Bills & Top-ups"),
        "telenor" to LexiconEntry("Telenor Top-up", "Bills & Top-ups"),
        "ufone" to LexiconEntry("Ufone Top-up", "Bills & Top-ups"),
        "load" to LexiconEntry("Mobile Load", "Bills & Top-ups"),
        "easypaisa" to LexiconEntry("Easypaisa", "Bills & Top-ups"),
        "jazzcash" to LexiconEntry("JazzCash", "Bills & Top-ups"),
        "maasi" to LexiconEntry("Domestic Help", "Household Services"),
        "dhobi" to LexiconEntry("Laundry / Dhobi", "Household Services"),
        "nai" to LexiconEntry("Barber / Salon", "Household Services"),
        "plumber" to LexiconEntry("Plumber", "Household Services"),
        "electrician" to LexiconEntry("Electrician", "Household Services"),
        "mistri" to LexiconEntry("Repair / Mistri", "Household Services"),
        "tuition" to LexiconEntry("Tuition Fee", "Household Services"),
        "pharmacy" to LexiconEntry("Pharmacy", "Health"),
        "medicine" to LexiconEntry("Medicine", "Health"),
        "dawai" to LexiconEntry("Medicine", "Health"),
        "doctor" to LexiconEntry("Doctor Visit", "Health"),
        "committee" to LexiconEntry("Committee Savings", "Giving & Savings"),
        "zakat" to LexiconEntry("Zakat", "Giving & Savings"),
        "sadqa" to LexiconEntry("Sadqa", "Giving & Savings"),
        "eidi" to LexiconEntry("Eidi", "Giving & Savings"),
        "udhaar" to LexiconEntry("Udhaar / Loan", "Giving & Savings"),
        "qarz" to LexiconEntry("Qarz / Loan", "Giving & Savings")
    )

    fun normalizeDigits(input: String): String =
        input.map { urduDigitMap[it] ?: it }.joinToString("")

    fun isComplexPhrase(rawText: String): Boolean {
        val lower = rawText.lowercase(Locale.ROOT)
        val hasSplit = lower.contains("split ") || lower.contains("with ") || lower.contains("share")
        val hasMultiSep = lower.contains(",") || lower.contains(" aur ") || lower.contains(" and ")
        val hasApprox = lower.contains("about ") || lower.contains("taqreeban") || lower.contains("roughly")
        return hasSplit || hasMultiSep || hasApprox
    }

    fun parse(
        rawInput: String,
        defaultCurrency: SupportedCurrency,
        learnedRules: List<MerchantRule> = emptyList()
    ): List<ParsedExpenseDraft> {
        val normalized = normalizeDigits(rawInput).trim()
        if (normalized.isEmpty()) return emptyList()

        // Split multi-expense phrases on commas, "and", "aur", "اور"
        val segments = normalized
            .split(Regex("""\s*,\s*|\s+\band\b\s+|\s+\baur\b\s+|\s+اور\s+""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val results = mutableListOf<ParsedExpenseDraft>()
        for (segment in segments) {
            val draft = parseSingleSegment(segment, defaultCurrency, learnedRules)
            if (draft != null) {
                results.add(draft)
            }
        }

        if (results.isEmpty()) {
            val fallback = parseSingleSegment(normalized, defaultCurrency, learnedRules)
            if (fallback != null) results.add(fallback)
        }
        return results
    }

    fun parseBankSms(
        smsText: String,
        defaultCurrency: SupportedCurrency,
        learnedRules: List<MerchantRule> = emptyList()
    ): ParsedExpenseDraft? {
        val normalized = normalizeDigits(smsText).trim()
        if (normalized.isEmpty()) return null

        val currency = detectCurrency(normalized, defaultCurrency)
        val amountRegex = Regex(
            """(?:PKR|Rs\.?|INR|USD|\$|AED|GBP|£|EUR|€|SAR)?\s*(\d[\d,]*(?:\.\d{1,2})?)\s*(?:PKR|Rs\.?|INR|USD|AED|GBP|EUR|SAR)?""",
            RegexOption.IGNORE_CASE
        )
        val match = amountRegex.findAll(normalized)
            .mapNotNull { m ->
                val rawNum = m.groupValues[1].replace(",", "").toDoubleOrNull()
                if (rawNum != null && rawNum > 0.0) rawNum else null
            }
            .firstOrNull() ?: return null

        val merchantMatch = Regex(
            """(?:at|to|via|merchant|paid to)\s+([A-Za-z0-9 '&.\-]{2,40})""",
            RegexOption.IGNORE_CASE
        ).find(normalized)
        val rawMerchant = merchantMatch?.groupValues?.get(1)?.trim()
            ?.replace(Regex("""\s+on\s+.*$""", RegexOption.IGNORE_CASE), "")
            ?: "Bank Transfer"

        val (merchant, category) = resolveMerchantAndCategory(
            segment = "$rawMerchant $normalized",
            fallbackMerchant = rawMerchant,
            learnedRules = learnedRules
        )

        return ParsedExpenseDraft(
            amountMinor = (match * 100.0).roundToLong(),
            currency = currency,
            merchant = merchant,
            category = category,
            note = "Parsed from bank alert",
            confidence = 0.88,
            needsReview = false,
            parsedByAi = false
        )
    }

    private fun parseSingleSegment(
        segment: String,
        defaultCurrency: SupportedCurrency,
        learnedRules: List<MerchantRule>
    ): ParsedExpenseDraft? {
        val lower = segment.lowercase(Locale.ROOT)
        val currency = detectCurrency(segment, defaultCurrency)
        val amountValue = extractAmountIgnoringUnitQuantities(lower)

        val splitSummary = if (lower.contains("split ") || lower.contains(" with ")) {
            val withMatch = Regex("""with\s+([A-Za-z0-9 ,&]+)$""", RegexOption.IGNORE_CASE).find(segment)
            withMatch?.groupValues?.get(1)?.trim()?.let { "Split with $it" } ?: "Split expense"
        } else null

        val (merchant, category) = resolveMerchantAndCategory(
            segment = lower,
            fallbackMerchant = inferMerchantFromText(segment),
            learnedRules = learnedRules
        )

        val needsReview = amountValue == null || amountValue <= 0.0 ||
            lower.contains("about ") || lower.contains("roughly")

        val finalAmountMinor = ((amountValue ?: 0.0) * 100.0).roundToLong()

        return ParsedExpenseDraft(
            amountMinor = finalAmountMinor,
            currency = currency,
            merchant = merchant,
            category = category,
            note = if (segment.length <= 120) segment else segment.take(120),
            splitSummary = splitSummary,
            confidence = if (needsReview) 0.55 else 0.86,
            needsReview = needsReview,
            parsedByAi = false
        )
    }

    private fun detectCurrency(text: String, fallback: SupportedCurrency): SupportedCurrency {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            lower.contains("$") || lower.contains("usd") || lower.contains("dollar") || lower.contains("bucks") -> SupportedCurrency.USD
            lower.contains("pkr") || Regex("""\brs\.?\b""").containsMatchIn(lower) || lower.contains("rupay") -> SupportedCurrency.PKR
            lower.contains("₹") || lower.contains("inr") -> SupportedCurrency.INR
            lower.contains("aed") || lower.contains("dirham") -> SupportedCurrency.AED
            lower.contains("£") || lower.contains("gbp") || lower.contains("pound") -> SupportedCurrency.GBP
            lower.contains("€") || lower.contains("eur") || lower.contains("euro") -> SupportedCurrency.EUR
            lower.contains("sar") || lower.contains("riyal") -> SupportedCurrency.SAR
            else -> fallback
        }
    }

    private fun extractAmountIgnoringUnitQuantities(lower: String): Double? {
        // 1. Check shorthand numbers like 2k, 1.5k, 1,200, 14.50
        val tokens = lower.replace(",", "")
            .split(Regex("""\s+"""))
            .map { it.trim('.', '?', '!', ':', ';', '$', '₹', '£', '€') }
            .filter { it.isNotEmpty() }

        val numericCandidates = mutableListOf<Double>()
        var i = 0
        while (i < tokens.size) {
            val tok = tokens[i]
            val nextTok = tokens.getOrNull(i + 1)

            // Skip unit quantities like "2 kilo", "do kilo", "1 dozen"
            val isUnitNext = nextTok != null && nextTok in unitWords

            // Shorthand "2k" or "1.5k"
            val kMatch = Regex("""^(\d+(?:\.\d+)?)k$""").find(tok)
            if (kMatch != null) {
                val value = kMatch.groupValues[1].toDoubleOrNull()
                if (value != null && !isUnitNext) numericCandidates.add(value * 1000.0)
                i++
                continue
            }

            // Plain numeric token
            val plainNum = tok.toDoubleOrNull()
            if (plainNum != null) {
                if (isUnitNext) {
                    i += 2
                    continue
                }
                val mult = nextTok?.let { multipliers[it] }
                if (mult != null) {
                    numericCandidates.add(plainNum * mult)
                    i += 2
                } else {
                    numericCandidates.add(plainNum)
                    i++
                }
                continue
            }

            // Number word + optional multiplier ("do hazaar", "dhai sau", "twenty")
            val wordVal = numberWords[tok]
            if (wordVal != null) {
                if (isUnitNext) {
                    i += 2
                    continue
                }
                val mult = nextTok?.let { multipliers[it] }
                if (mult != null) {
                    numericCandidates.add(wordVal * mult)
                    i += 2
                } else {
                    numericCandidates.add(wordVal)
                    i++
                }
                continue
            }

            i++
        }

        // Prefer the last or largest realistic monetary amount (e.g., "do kilo aloo 400" -> 400)
        return numericCandidates.lastOrNull()
    }

    private fun resolveMerchantAndCategory(
        segment: String,
        fallbackMerchant: String,
        learnedRules: List<MerchantRule>
    ): Pair<String, String> {
        val lower = segment.lowercase(Locale.ROOT)
        // 1. User's learned correction rules always take highest priority
        for (rule in learnedRules) {
            if (rule.aliasNormalized.isNotBlank() && lower.contains(rule.aliasNormalized.lowercase(Locale.ROOT))) {
                return rule.canonicalMerchant to rule.category
            }
        }
        // 2. Built-in multilingual lexicon
        for ((key, entry) in merchantLexicon) {
            if (Regex("""\b${Regex.escape(key)}\b""").containsMatchIn(lower) || lower.contains(key)) {
                return entry.canonicalMerchant to entry.category
            }
        }
        return fallbackMerchant to "Other"
    }

    private fun inferMerchantFromText(raw: String): String {
        val cleaned = raw
            .replace(Regex("""(?i)\b(spent|paid|for|on|at|ka|ki|ke|the|and|aur|split|with|rs\.?|pkr|inr|usd|aed|gbp|eur|sar|bucks|rupees|about|roughly)\b"""), " ")
            .replace(Regex("""\d+(?:[.,]\d+)?k?"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.isBlank()) return "Quick Expense"
        return cleaned.split(" ").take(3).joinToString(" ") { word ->
            word.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString() }
        }
    }
}
