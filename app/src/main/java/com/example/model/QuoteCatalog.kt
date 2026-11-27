package com.example.model

import java.util.Calendar

data class DailyQuote(
    val id: Int,
    val quote: String,
    val author: String,
    val urduTranslation: String,
    val iqPrinciple: String,
    val actionTip: String
)

object QuoteCatalog {
    val quotes: List<DailyQuote> = listOf(
        DailyQuote(
            id = 1,
            quote = "A budget is telling your money where to go instead of wondering where it went.",
            author = "Dave Ramsey",
            urduTranslation = "بجٹ اپنے پیسوں کو راستہ دکھانے کا نام ہے، نہ کہ بعد میں حیران ہونے کا۔",
            iqPrinciple = "Intentional Allocation",
            actionTip = "Give every category a ceiling before the week begins."
        ),
        DailyQuote(
            id = 2,
            quote = "Beware of little expenses; a small leak will sink a great ship.",
            author = "Benjamin Franklin",
            urduTranslation = "چھوٹے اخراجات سے ہوشیار رہیں؛ ایک چھوٹا سوراخ بڑے جہاز کو ڈبو سکتا ہے۔",
            iqPrinciple = "Micro-Spend Awareness",
            actionTip = "Log chai, snacks, and delivery fees in 3 seconds right as you pay."
        ),
        DailyQuote(
            id = 3,
            quote = "Do not save what is left after spending, but spend what is left after saving.",
            author = "Warren Buffett",
            urduTranslation = "خرچ کرنے کے بعد جو بچے اسے نہ بچائیں، بلکہ بچت کے بعد جو بچے اسے خرچ کریں۔",
            iqPrinciple = "Pay Yourself First",
            actionTip = "Move savings or committee contributions on payday before discretionary spending."
        ),
        DailyQuote(
            id = 4,
            quote = "Financial freedom is available to those who learn about it and work for it.",
            author = "Robert Kiyosaki",
            urduTranslation = "مالی آزادی ان لوگوں کو ملتی ہے جو اس کا علم حاصل کرتے ہیں اور محنت کرتے ہیں۔",
            iqPrinciple = "Compounding Financial IQ",
            actionTip = "Spend 60 seconds every Sunday reviewing your top 3 spending categories."
        ),
        DailyQuote(
            id = 5,
            quote = "Price is what you pay. Value is what you get.",
            author = "Warren Buffett",
            urduTranslation = "قیمت وہ ہے جو آپ ادا کرتے ہیں، اور قدر وہ ہے جو آپ کو ملتی ہے۔",
            iqPrinciple = "Value-First Spending",
            actionTip = "Pause before impulse purchases: ask if you will value it 30 days from now."
        ),
        DailyQuote(
            id = 6,
            quote = "Wealth consists not in having great possessions, but in having few wants.",
            author = "Epictetus",
            urduTranslation = "دولت زیادہ چیزیں جمع کرنے میں نہیں بلکہ کم خواہشات رکھنے میں ہے۔",
            iqPrinciple = "Lifestyle Margin",
            actionTip = "Keep fixed monthly bills lean so unexpected cash shocks never derail you."
        ),
        DailyQuote(
            id = 7,
            quote = "It is not your salary that makes you rich, it is your spending habits.",
            author = "Charles A. Jaffe",
            urduTranslation = "آپ کو تنخواہ امیر نہیں بناتی، بلکہ آپ کے خرچ کرنے کی عادات بناتی ہیں۔",
            iqPrinciple = "Habit Over Income",
            actionTip = "Track cash and digital transfers alike—untracked cash vanishes fastest."
        ),
        DailyQuote(
            id = 8,
            quote = "Never spend your money before you have earned it.",
            author = "Thomas Jefferson",
            urduTranslation = "کمانے سے پہلے کبھی پیسہ خرچ نہ کریں۔",
            iqPrinciple = "Zero Debt Drag",
            actionTip = "Clear small udhaar and split balances weekly before starting new tabs."
        ),
        DailyQuote(
            id = 9,
            quote = "An investment in knowledge pays the best interest.",
            author = "Benjamin Franklin",
            urduTranslation = "علم میں سرمایہ کاری سب سے بہترین منافع دیتی ہے۔",
            iqPrinciple = "Skill Dividend",
            actionTip = "Audit recurring subscriptions today and redirect one unused plan to learning."
        ),
        DailyQuote(
            id = 10,
            quote = "Money is a terrible master but an excellent servant.",
            author = "P.T. Barnum",
            urduTranslation = "پیسہ ایک برا آقا ہے مگر ایک بہترین خادم بن سکتا ہے۔",
            iqPrinciple = "Calm Control",
            actionTip = "Set a 70% guardrail alert so you adjust calmly mid-month."
        ),
        DailyQuote(
            id = 11,
            quote = "The habit of saving is itself an education; it fosters every virtue.",
            author = "T.T. Munger",
            urduTranslation = "بچت کی عادت خود ایک تربیت ہے جو زندگی میں نظم و ضبط لاتی ہے۔",
            iqPrinciple = "Consistency Beats Perfection",
            actionTip = "Keep your logging streak alive—even a single Rs 50 chai entry counts."
        ),
        DailyQuote(
            id = 12,
            quote = "When money is realized in the mind, it becomes easier to manage in the pocket.",
            author = "MicMint Financial IQ",
            urduTranslation = "جب پیسے کا حساب ذہن میں واضح ہو تو جیب سنبھالنا آسان ہو جاتا ہے۔",
            iqPrinciple = "Two-Second Reflection",
            actionTip = "Check your remaining safe-to-spend balance right after each voice log."
        )
    )

    fun quoteForToday(): DailyQuote {
        val dayOfYear = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        return quotes[dayOfYear % quotes.size]
    }
}
