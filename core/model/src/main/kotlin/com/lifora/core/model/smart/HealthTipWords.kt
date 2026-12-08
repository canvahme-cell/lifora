package com.lifora.core.model.smart

/**
 * Whether a piece of text (shared, copied or captured) reads like a health tip, so Lifora can suggest keeping it in
 * the medicine guide: it talks about health (body, illness, medicine, food, sleep, exercise) and is advice, not a
 * task or money. Bangla and English.
 */
object HealthTipWords {
    private val HEALTH = listOf(
        "স্বাস্থ্য", "ডাক্তার", "রোগ", "ঔষধ", "ওষুধ", "ভিটামিন", "ডায়াবেটিস", "প্রেশার", "রক্তচাপ", "হার্ট", "হৃদ", "ঘুম", "ব্যায়াম",
        "পুষ্টি", "জ্বর", "কাশি", "সর্দি", "গ্যাস্ট্রিক", "অ্যাসিডিটি", "কোলেস্টেরল", "ওজন", "ক্যালসিয়াম", "আয়রন", "প্রোটিন", "পানি পান",
        "রক্ত", "লিভার", "কিডনি", "চোখ", "দাঁত", "ত্বক", "চুল", "হাড়", "ব্যথা", "মাথাব্যথা", "অ্যালার্জি", "ইমিউন", "রোগপ্রতিরোধ", "সুগার",
        "health", "doctor", "disease", "medicine", "vitamin", "diabetes", "blood pressure", "heart", "sleep", "exercise",
        "nutrition", "fever", "cough", "cold", "gastric", "acidity", "cholesterol", "weight", "calcium", "iron", "protein",
        "hydrat", "liver", "kidney", "skin", "immune", "symptom", "pain", "allergy", "sugar", "workout", "diet",
    )
    private val ADVICE = listOf(
        "টিপস", "উপকার", "উপকারিতা", "উচিত", "এড়িয়ে", "নিয়ম", "উপায়", "কমায়", "বাড়ায়", "সাহায্য করে", "ভালো রাখে", "নিয়মিত", "প্রতিদিন",
        "tip", "benefit", "should", "avoid", "helps", "reduce", "boost", "daily", "regularly", "how to", "ways to", "good for",
    )

    fun looksLikeTip(text: String): Boolean {
        val t = text.lowercase()
        if (t.length < 25) return false
        val health = HEALTH.count { t.contains(it) }
        val advice = ADVICE.count { t.contains(it) }
        return health >= 2 && advice >= 1 || health >= 3
    }
}
