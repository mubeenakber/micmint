# MicMint — Voice-First Expense Tracker & Financial IQ Companion

**Log spending in 3 seconds. Raise your financial IQ.**

MicMint is an offline-first Android personal and household expense tracker built with **Kotlin**, **Jetpack Compose**, **Material Design 3**, **Room (SQLite)**, and **Firebase AI Logic**. No sign-in or account is required—open the app and start logging immediately by voice, discreet Whisper text, receipt photo, or bank SMS alert.

---

## Key Features

- **Zero Sign-In, Local-First Privacy**
  - Opens directly to your expense dashboard with zero login required.
  - All expenses, budgets, learned merchant rules, and split ledgers are stored privately on-device using **Room (SQLite)**.
- **Zero-Wait Expense Capture & Voice Logging**
  - **Voice Recording:** Tap the mic to record natural speech; MicMint processes audio in the background so you can keep logging or browsing without waiting.
  - **Whisper Mode:** Discreet one-line text logging for public spaces—parses amounts, merchants, categories, and multi-item splits in milliseconds.
- **Multilingual & Local Lexicon Support**
  - Understands **English**, **Urdu / Roman Urdu**, and **Punjabi** phrases and number words (e.g., `"do hazaar ka grocery"`, `"chai 150 aur careem 450"`, `"do kilo aloo 400"`, `"Burger 800, taxi 350, and 200 for water"`).
  - Instant edit & merchant rule learning (*tap-to-fix* remembers your preferred merchant name and category).
- **Multi-Currency & Flexible Formatting**
  - Supports **PKR, USD, INR, AED, GBP, EUR, SAR** with automatic conversion into your base currency.
  - Switch between **South Asian (Lakh / Crore: `1,25,000`)** and **Standard (`100,000`)** number grouping.
- **Receipt Photo Extraction & Reconciliation**
  - Pick receipt images via the Android Photo Picker (no broad storage permissions required), extract totals, and reconcile against recent voice/text entries.
- **Bank Alert Parser**
  - Paste bank SMS alerts or use Android's **Share** sheet directly from your messaging app to extract transaction amounts and merchants.
- **Budgets, Guardrails & Weekly Insights**
  - Real-time category budgets with remaining safe-to-spend balances, rollover support, and alerts at 70%, 90%, and 100%.
  - Forgiving logging streaks, recurring-merchant detection, weekly spending recap, and **CSV / JSON export**.
- **Couples & Household Split Ledger**
  - Track shared household or trip expenses on-device, pick who paid, and mark splits as settled in one tap.
- **Daily Financial Quote of the Day**
  - Daily financial IQ quote card with English & Urdu insights, actionable tips, and optional scheduled notifications.

---

## Requirements

- **Android:** Android 7.0 (API 24) or higher (`targetSdk = 36`)
- **Account:** None required! Everything works locally out of the box.
- **Optional Permissions:**
  - `RECORD_AUDIO` — only used when recording voice notes (Whisper text logging works without microphone access)
  - `POST_NOTIFICATIONS` — optional for daily Financial Quote and budget guardrail alerts
  - `INTERNET` / `ACCESS_NETWORK_STATE` — optional for AI voice transcription, receipt scanning, and weekly AI insights

---

## How to Download & Install (For Mobile Users)

1. Go to the **Releases** section of this GitHub repository and download the latest `.apk` file.
2. On your Android phone, open the downloaded `.apk` file.
3. If prompted by Android, enable **Install unknown apps** for your browser or file manager.
4. Tap **Install** and open **MicMint**—no login needed.

---

## How to Build from Source (For Developers)

### Prerequisites
- **Android Studio** (Ladybug / Koala or newer)
- **JDK 11** or higher
- **Android SDK** (API 36)

### Setup & Build Steps

1. **Clone the repository:**
   ```bash
   git clone <your-repo-url>
   cd <repo-folder>
   ```
2. **Build the APK in Android Studio:**
   - Open the project folder in Android Studio and allow Gradle sync to complete.
   - Select **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
   - Locate the generated APK at `app/build/outputs/apk/debug/app-debug.apk`.
3. **Or build via Gradle CLI:**
   ```bash
   gradle assembleDebug
   ```

### Running Unit Tests

Run the fast JVM unit test suite (covers instant entry routing, lexicon parsing, voice WAV formatting, quotes, and currency conversion):

```bash
gradle :app:testDebugUnitTest --tests "com.example.FastEntryAndDomainTest" --tests "com.example.LocalLexiconParserTest" --tests "com.example.VoiceAiParsingTest" --tests "com.example.ExampleUnitTest"
```

---

## Tech Stack

- **UI:** Jetpack Compose, Material Design 3, Navigation Compose
- **Architecture:** MVVM with Kotlin Coroutines & `StateFlow`
- **Local Database & Preferences:** Room (SQLite + KSP), Jetpack DataStore
- **AI Features:** Firebase AI Logic & Firebase App Check (no sign-in required)
