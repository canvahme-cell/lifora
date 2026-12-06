package com.lifora.core.model.records

/**
 * Search by meaning without a big model: words that mean the same thing in daily Bangladeshi life, in Bangla,
 * English and Banglish. Searching "ডাক্তার" also finds "hospital" and "ওষুধ"; "transport" finds "রিকশা" and "পাঠাও".
 */
object Concepts {
    private val GROUPS: List<Set<String>> = listOf(
        setOf("বাজার", "bazar", "bajar", "grocery", "groceries", "মুদি", "চাল", "ডাল", "সবজি", "মাছ", "মাংস", "তেল", "ডিম", "vegetable", "rice", "fish", "meat"),
        setOf("ডাক্তার", "doctor", "daktar", "হাসপাতাল", "hospital", "ক্লিনিক", "clinic", "ওষুধ", "osudh", "medicine", "ফার্মেসি", "pharmacy", "টেস্ট", "test", "চিকিৎসা", "treatment", "health", "স্বাস্থ্য"),
        setOf("বিদ্যুৎ", "electricity", "কারেন্ট", "current", "desco", "dpdc", "পল্লী", "palli", "নেসকো", "nesco", "বিদ্যুৎ বিল", "electric"),
        setOf("ইন্টারনেট", "internet", "wifi", "ওয়াইফাই", "broadband", "ব্রডব্যান্ড", "link3", "isp"),
        setOf("যাতায়াত", "transport", "রিকশা", "rickshaw", "riksha", "সিএনজি", "cng", "বাস", "bus", "uber", "উবার", "pathao", "পাঠাও", "ট্রেন", "train", "fare", "লঞ্চ", "launch"),
        setOf("বেতন", "salary", "মাইনে", "বেতনের", "payroll", "wage"),
        setOf("ভাড়া", "rent", "বাসা ভাড়া", "house rent", "bhara", "flat"),
        setOf("মোবাইল", "mobile", "recharge", "রিচার্জ", "flexiload", "ফ্লেক্সি", "টপআপ", "topup", "gp", "grameenphone", "robi", "রবি", "banglalink", "বাংলালিংক", "airtel"),
        setOf("খাবার", "food", "restaurant", "রেস্টুরেন্ট", "হোটেল", "lunch", "dinner", "breakfast", "নাস্তা", "nasta", "চা", "tea", "coffee", "কফি", "foodpanda"),
        setOf("পড়াশোনা", "education", "স্কুল", "school", "কলেজ", "college", "টিউশন", "tuition", "বই", "book", "কোচিং", "coaching", "exam", "পরীক্ষা"),
        setOf("গ্যাস", "gas", "titas", "তিতাস", "সিলিন্ডার", "cylinder", "lpg"),
        setOf("পানি", "water", "wasa", "ওয়াসা"),
        setOf("বিকাশ", "bkash", "bikash"),
        setOf("নগদ", "nagad"),
        setOf("রকেট", "rocket", "dbbl"),
        setOf("ধার", "loan", "dhar", "দেনা", "পাওনা", "due", "debt", "borrow", "lend"),
        setOf("কাপড়", "clothes", "জামা", "shirt", "শার্ট", "প্যান্ট", "pant", "শাড়ি", "saree", "জুতা", "shoe", "shoes"),
        setOf("উপহার", "gift", "গিফট", "দান", "donation", "সদকা", "zakat", "যাকাত"),
        setOf("মেরামত", "repair", "সার্ভিস", "service", "মিস্ত্রি", "mechanic", "ঠিক করা"),
        setOf("মিটিং", "meeting", "বৈঠক", "call", "কল"),
        setOf("জন্মদিন", "birthday", "বার্থডে", "anniversary", "বিবাহবার্ষিকী"),
        setOf("পাসপোর্ট", "passport", "ভিসা", "visa", "nid", "এনআইডি", "জাতীয় পরিচয়পত্র", "license", "লাইসেন্স"),
        setOf("বীমা", "insurance", "ইন্স্যুরেন্স", "policy", "পলিসি", "premium", "প্রিমিয়াম"),
    )

    private val index: Map<String, Set<String>> by lazy {
        val m = HashMap<String, MutableSet<String>>()
        GROUPS.forEach { g -> g.forEach { w -> m.getOrPut(w.lowercase()) { mutableSetOf() } += g.map { it.lowercase() } } }
        m
    }

    /** The word itself first, then words with the same meaning (only for words of 2+ letters). */
    fun expand(word: String): List<String> {
        val w = word.lowercase().trim()
        if (w.length < 2) return listOf(w)
        val same = index[w] ?: index.entries.firstOrNull { (k, _) -> w.length >= 3 && k.length >= 3 && (k.startsWith(w) || w.startsWith(k)) }?.value.orEmpty()
        return (listOf(w) + same.filter { it != w }).distinct()
    }

    /** Spelling slips: the word without its last letter, and without an English plural "s". */
    fun loose(word: String): List<String> = buildList {
        if (word.length >= 5) add(word.dropLast(1))
        if (word.length >= 4 && word.endsWith("s")) add(word.removeSuffix("s"))
    }.distinct()
}
