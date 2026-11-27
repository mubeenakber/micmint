package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.AppLanguage
import com.example.model.MerchantRule
import com.example.model.MicMintCategories
import com.example.model.ParsedExpenseDraft
import com.example.model.SupportedCurrency
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.roundToLong

private const val TAG = "MicMintAiService"
private const val MODEL_NAME = "gemini-3.8-flash"
private const val FAST_PARSE_MODEL_NAME = "gemini-3.5-flash-lite"
private const val AI_TIMEOUT_MS = 45_000L
private const val MAX_INLINE_AUDIO_BYTES = 19 * 1024 * 1024

data class VoiceAiParseResult(
    val transcript: String,
    val drafts: List<ParsedExpenseDraft>
)

class MicMintAiService {

    private val expenseSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "expenses" to Schema.array(
                    description = "List of parsed individual expenses from the input",
                    items = Schema.obj(
                        properties = mapOf(
                            "amountMajor" to Schema.double(description = "Numeric amount in major currency units, e.g., 14.50 or 2000.0"),
                            "currency" to Schema.enumeration(
                                values = listOf("PKR", "USD", "INR", "AED", "GBP", "EUR", "SAR"),
                                description = "ISO currency code; use user default currency when unspecified"
                            ),
                            "merchant" to Schema.string(description = "Normalized canonical merchant or concise item name (max 60 chars)"),
                            "category" to Schema.string(description = "Best matching budget category"),
                            "note" to Schema.string(description = "Short helpful note or line items summary"),
                            "splitSummary" to Schema.string(description = "If split with people, concise summary like Split with Sara & Ahmed", nullable = true),
                            "confidence" to Schema.double(description = "Confidence from 0.0 to 1.0"),
                            "needsReview" to Schema.boolean(description = "True if amount or currency is ambiguous, e.g. 'about forty'")
                        ),
                        optionalProperties = listOf("note", "splitSummary")
                    )
                )
            )
        )
    }

    private val voiceTranscriptSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "transcript" to Schema.string(
                    description = "Accurate verbatim transcript of the spoken expense note (preserve English, Roman Urdu, Urdu script, or Punjabi naturally)"
                ),
                "expenses" to Schema.array(
                    description = "Structured expenses parsed from the spoken transcript",
                    items = Schema.obj(
                        properties = mapOf(
                            "amountMajor" to Schema.double(description = "Numeric amount in major currency units, e.g., 14.50 or 2000.0"),
                            "currency" to Schema.enumeration(
                                values = listOf("PKR", "USD", "INR", "AED", "GBP", "EUR", "SAR"),
                                description = "ISO currency code; use user default currency when unspecified"
                            ),
                            "merchant" to Schema.string(description = "Normalized canonical merchant or concise item name (max 60 chars)"),
                            "category" to Schema.string(description = "Best matching budget category"),
                            "note" to Schema.string(description = "Short helpful note or line items summary"),
                            "splitSummary" to Schema.string(description = "If split with people, concise summary like Split with Sara & Ahmed", nullable = true),
                            "confidence" to Schema.double(description = "Confidence from 0.0 to 1.0"),
                            "needsReview" to Schema.boolean(description = "True if amount or currency is ambiguous")
                        ),
                        optionalProperties = listOf("note", "splitSummary")
                    )
                )
            )
        )
    }

    private val structuredModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FAST_PARSE_MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = expenseSchema
                temperature = 0.2f
            }
        )
    }

    private val receiptModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = expenseSchema
                temperature = 0.2f
            }
        )
    }

    private val voiceAudioModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = voiceTranscriptSchema
                temperature = 0.2f
            }
        )
    }

    private val coachModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                temperature = 0.5f
            }
        )
    }

    suspend fun parseExpensesWithAi(
        rawText: String,
        defaultCurrency: SupportedCurrency,
        language: AppLanguage,
        learnedRules: List<MerchantRule>,
        categories: List<String> = MicMintCategories.defaultCategories
    ): Result<List<ParsedExpenseDraft>> {
        return try {
            val rulesContext = if (learnedRules.isEmpty()) {
                "None yet"
            } else {
                learnedRules.take(20).joinToString("; ") {
                    "${it.aliasNormalized} -> ${it.canonicalMerchant} (${it.category})"
                }
            }
            val prompt = """
                You are MicMint's multilingual financial transaction parser & smart categorizer.
                Parse the user's expense input into one or more structured transactions and assign the best matching category.
                Handle code-switching between English, Roman Urdu, Urdu script, and Punjabi.
                Category guide (ALWAYS pick the most accurate specific category from Allowed categories; use 'Other' ONLY if nothing fits):
                - Groceries: supermarket, produce, meat, milk, bread, pantry, sabzi, kiryana
                - Dining: restaurants, cafes, tea/chai, coffee, fast food, snacks, food delivery
                - Transport: taxi, Uber, Careem, inDrive, Bykea, petrol/fuel, parking, metro, bus
                - Bills & Top-ups: electricity, gas, water utility, internet/wifi, mobile load, phone plan, streaming/subscriptions (Netflix, Spotify)
                - Household Services: rent, maid/domestic help, laundry, repairs, plumber, electrician, barber/salon, tuition
                - Shopping: clothing, shoes, electronics, Amazon/Daraz, gifts, home goods, accessories
                - Health: doctor, dentist, pharmacy, medicine, hospital, lab tests, gym/fitness
                - Giving & Savings: charity, zakat, sadqa, gifts of money, savings, committee, loan/udhaar
                - Travel: flights, hotels, train tickets, vacation booking
                Examples:
                - "do hazaar ka grocery" -> amountMajor: 2000, currency: ${defaultCurrency.code}, category: Groceries
                - "do kilo aloo 400 aur chai 150" -> TWO expenses: 400 (Groceries) and 150 (Dining)
                - "Netflix 1500" -> merchant: "Netflix", category: "Bills & Top-ups", amountMajor: 1500
                - "Split dinner 4500 with Sara and Ahmed" -> amountMajor: 4500, category: "Dining", splitSummary: "Split 3 ways with Sara & Ahmed"

                User default currency: ${defaultCurrency.code}
                User preferred language: ${language.label}
                Allowed categories: ${categories.joinToString(", ")}
                User's learned merchant rules (ALWAYS prioritize these): $rulesContext

                Input to parse:
                "$rawText"
            """.trimIndent()

            val jsonStr = withContext(Dispatchers.IO) {
                withTimeout(AI_TIMEOUT_MS) {
                    structuredModel.generateContent(prompt).text
                }
            } ?: error("Gemini returned empty response.")
            Result.success(parseJsonDrafts(jsonStr, defaultCurrency))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI expense parsing timed out", e)
            Result.failure(Exception("AI parsing timed out. Using offline parser instead."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI expense parsing failed", e)
            Result.failure(e)
        }
    }

    suspend fun transcribeAndParseVoiceAudio(
        audioBytes: ByteArray,
        mimeType: String = "audio/wav",
        defaultCurrency: SupportedCurrency,
        language: AppLanguage,
        learnedRules: List<MerchantRule>,
        categories: List<String> = MicMintCategories.defaultCategories
    ): Result<VoiceAiParseResult> {
        if (audioBytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("Recorded audio is empty."))
        }
        if (audioBytes.size > MAX_INLINE_AUDIO_BYTES) {
            return Result.failure(IllegalArgumentException("Voice recording exceeds the 19MB upload limit. Keep notes under 60 seconds."))
        }
        return try {
            val rulesContext = if (learnedRules.isEmpty()) {
                "None yet"
            } else {
                learnedRules.take(20).joinToString("; ") {
                    "${it.aliasNormalized} -> ${it.canonicalMerchant} (${it.category})"
                }
            }
            val prompt = """
                Listen carefully to this voice expense recording for MicMint.
                1) Transcribe what the speaker said verbatim in 'transcript'. The speaker may use ${language.label} or mix English, Roman Urdu, Urdu, and Punjabi (e.g., "do hazaar ka grocery", "chai 150 aur careem 450").
                2) Parse the transcript into one or more structured expense items in 'expenses' and categorize each one accurately.
                   - Split multi-item recordings into separate entries.
                   - Do not confuse item unit quantities (like "do kilo aloo 400") with currency amounts; the money amount is 400.
                   - Always choose the best specific category from Allowed categories (Groceries, Dining, Transport, Bills & Top-ups, Household Services, Shopping, Health, Giving & Savings, Travel); use 'Other' only as a last resort.
                   - If no expense or clear speech is present, return an empty 'expenses' array and describe what you heard in 'transcript'.

                User default currency: ${defaultCurrency.code}
                User preferred language: ${language.label}
                Allowed categories: ${categories.joinToString(", ")}
                User's learned merchant rules (ALWAYS prioritize these): $rulesContext
            """.trimIndent()

            val jsonStr = withContext(Dispatchers.IO) {
                Log.d(TAG, "Sending ${audioBytes.size} bytes ($mimeType) to Firebase AI ($MODEL_NAME)")
                val inputContent = content {
                    inlineData(audioBytes, mimeType)
                    text(prompt)
                }
                withTimeout(AI_TIMEOUT_MS) {
                    voiceAudioModel.generateContent(inputContent).text?.trim().orEmpty()
                }
            }

            if (jsonStr.isBlank()) {
                error("Gemini returned an empty response for the voice recording.")
            }
            Log.d(TAG, "Voice AI response received (${jsonStr.length} chars)")
            Result.success(parseVoiceJsonResult(jsonStr, defaultCurrency))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Voice audio AI parsing timed out", e)
            Result.failure(Exception("Voice AI transcription timed out after 45 seconds. Check your internet connection or use Whisper text below."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Voice audio AI parsing failed", e)
            Result.failure(
                Exception(e.localizedMessage ?: "Firebase AI could not process the voice recording.", e)
            )
        }
    }

    suspend fun parseReceiptImage(
        bitmap: Bitmap,
        defaultCurrency: SupportedCurrency,
        learnedRules: List<MerchantRule>,
        categories: List<String> = MicMintCategories.defaultCategories
    ): Result<List<ParsedExpenseDraft>> {
        return try {
            val rulesContext = learnedRules.take(15).joinToString("; ") {
                "${it.aliasNormalized} -> ${it.canonicalMerchant} (${it.category})"
            }
            val prompt = """
                Extract the total expense from this receipt image for MicMint.
                Use the final paid total (including tax/service if shown).
                Default currency if symbol is missing or ambiguous: ${defaultCurrency.code}.
                Allowed categories: ${categories.joinToString(", ")}.
                User merchant rules: $rulesContext.
                Include key line items concisely in 'note'.
            """.trimIndent()

            val jsonStr = withContext(Dispatchers.IO) {
                withTimeout(AI_TIMEOUT_MS) {
                    receiptModel.generateContent(
                        content {
                            image(bitmap)
                            text(prompt)
                        }
                    ).text
                }
            } ?: error("Gemini returned empty receipt extraction.")
            Result.success(parseJsonDrafts(jsonStr, defaultCurrency))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Receipt OCR timed out", e)
            Result.failure(Exception("Receipt scan timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Receipt OCR failed", e)
            Result.failure(e)
        }
    }

    suspend fun parseBankSmsWithAi(
        smsText: String,
        defaultCurrency: SupportedCurrency,
        learnedRules: List<MerchantRule>
    ): Result<List<ParsedExpenseDraft>> {
        return parseExpensesWithAi(
            rawText = "Bank/Wallet notification SMS: $smsText",
            defaultCurrency = defaultCurrency,
            language = AppLanguage.EN,
            learnedRules = learnedRules
        )
    }

    suspend fun generateWeeklyCoachInsight(
        weeklySummaryPrompt: String,
        language: AppLanguage
    ): Result<String> {
        return try {
            val prompt = """
                You are MicMint's Financial IQ Coach.
                Give a crisp, practical, encouraging 3-sentence weekly reflection based on this user's real spending summary.
                1) Highlight their biggest pattern or anomaly.
                2) Suggest one concrete, realistic money habit improvement for next week.
                3) Keep tone warm, clear, and zero-guilt.
                Preferred language style: ${language.label} (if Urdu/Punjabi, use clear English with friendly Roman Urdu/Punjabi flavor if helpful).

                Summary:
                $weeklySummaryPrompt
            """.trimIndent()

            val text = withContext(Dispatchers.IO) {
                withTimeout(AI_TIMEOUT_MS) {
                    coachModel.generateContent(prompt).text?.trim()
                }
            }
            if (text.isNullOrBlank()) {
                Result.failure(Exception("Coach returned an empty insight."))
            } else {
                Result.success(text)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Weekly insight timed out", e)
            Result.failure(Exception("Weekly coach timed out. Try again shortly."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Weekly insight failed", e)
            Result.failure(e)
        }
    }

    internal fun parseVoiceJsonResult(
        jsonString: String,
        defaultCurrency: SupportedCurrency
    ): VoiceAiParseResult {
        val root = JSONObject(jsonString)
        val transcript = root.optString("transcript", "").trim()
        val drafts = parseJsonDrafts(jsonString, defaultCurrency)
        return VoiceAiParseResult(transcript = transcript, drafts = drafts)
    }

    internal fun parseJsonDrafts(
        jsonString: String,
        defaultCurrency: SupportedCurrency
    ): List<ParsedExpenseDraft> {
        val root = JSONObject(jsonString)
        val arr = root.optJSONArray("expenses") ?: return emptyList()
        val list = mutableListOf<ParsedExpenseDraft>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val amountMajor = obj.optDouble("amountMajor", 0.0)
            val currency = SupportedCurrency.fromCode(obj.optString("currency", defaultCurrency.code))
            val merchant = obj.optString("merchant", "Expense").take(80).ifBlank { "Expense" }
            val rawCategory = obj.optString("category", "Other").take(40).ifBlank { "Other" }
            val category = MicMintCategories.defaultCategories.firstOrNull {
                it.equals(rawCategory, ignoreCase = true)
            } ?: "Other"
            val note = if (obj.isNull("note")) null else obj.optString("note").takeIf { it.isNotBlank() }
            val splitSummary = if (obj.isNull("splitSummary")) null else obj.optString("splitSummary").takeIf { it.isNotBlank() }
            val confidence = obj.optDouble("confidence", 0.9)
            val needsReview = obj.optBoolean("needsReview", confidence < 0.72 || amountMajor <= 0.0)

            list.add(
                ParsedExpenseDraft(
                    amountMinor = (amountMajor * 100.0).roundToLong().coerceAtLeast(0L),
                    currency = currency,
                    merchant = merchant,
                    category = category,
                    note = note,
                    splitSummary = splitSummary,
                    confidence = confidence,
                    needsReview = needsReview,
                    parsedByAi = true
                )
            )
        }
        return list
    }
}
