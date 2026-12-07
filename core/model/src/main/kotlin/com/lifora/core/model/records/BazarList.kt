package com.lifora.core.model.records

/**
 * Helpers for the bazar list ("what we need"): quantities with units, the category groups the list is shown in, and
 * the categories things are spent under. A category may be written as "sys:<key>" (a built-in category's key, e.g.
 * "sys:medicine"); it is turned into the real category when shown or recorded.
 */
object BazarList {
    const val MEDICINE_KEY = "sys:medicine"
    const val GROCERIES_KEY = "sys:groceries"

    /** "10 tablet" → ("10", "tablet"); "2.5kg" → ("2.5", "kg"); "" → ("1", ""). */
    fun splitQuantity(text: String): Pair<String, String> {
        val bn = "০১২৩৪৫৬৭৮৯"
        val t = text.trim().map { c -> bn.indexOf(c).takeIf { it >= 0 }?.let { '0' + it } ?: c }.joinToString("")
        val num = t.takeWhile { it.isDigit() || it == '.' || it == ',' }.replace(',', '.')
        val unit = t.drop(num.length).trim()
        return (num.ifBlank { "1" }) to unit
    }

    private val SPOKEN_NUMBERS = mapOf(
        "এক" to "1", "একটা" to "1", "একটি" to "1", "দুই" to "2", "দুটো" to "2", "দুটি" to "2", "তিন" to "3", "তিনটা" to "3", "চার" to "4", "চারটা" to "4",
        "পাঁচ" to "5", "পাঁচটা" to "5", "ছয়" to "6", "সাত" to "7", "আট" to "8", "নয়" to "9", "দশ" to "10", "বারো" to "12", "আধা" to "0.5", "আড়াই" to "2.5", "দেড়" to "1.5",
        "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "half" to "0.5", "ten" to "10", "twelve" to "12",
    )
    private val SPOKEN_UNITS = mapOf(
        "কেজি" to "কেজি", "kg" to "কেজি", "kilo" to "কেজি", "গ্রাম" to "গ্রাম", "gram" to "গ্রাম", "লিটার" to "লিটার", "litre" to "লিটার", "liter" to "লিটার",
        "ডজন" to "ডজন", "dozen" to "ডজন", "পিস" to "পিস", "piece" to "পিস", "টা" to "পিস", "প্যাকেট" to "প্যাকেট", "packet" to "প্যাকেট", "হালি" to "হালি", "আঁটি" to "আঁটি",
    )

    /**
     * A thing said aloud for the bazar list: "আলু দুই কেজি" or "২ কেজি আলু" → (name, quantity, unit). Words that are
     * not a number or a unit stay in the name; quantity and unit are empty when not said.
     */
    fun spoken(text: String): Triple<String, String, String> {
        val bn = "০১২৩৪৫৬৭৮৯"
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        var qty = ""
        var unit = ""
        val name = ArrayList<String>()
        words.forEach { w ->
            val latin = w.map { c -> bn.indexOf(c).takeIf { it >= 0 }?.let { '0' + it } ?: c }.joinToString("")
            val low = latin.lowercase().trimEnd('।', ',', '.')
            val num = low.toDoubleOrNull()?.let { low } ?: SPOKEN_NUMBERS[low]
            val u = SPOKEN_UNITS[low]
            when {
                num != null && qty.isEmpty() -> qty = num
                u != null && unit.isEmpty() -> unit = u
                else -> name += w
            }
        }
        return Triple(name.joinToString(" ").ifBlank { text.trim() }, qty, unit)
    }

    /** "2" + "3" → "5"; when either is not a number, the newer one wins. */
    fun addQuantity(a: String, b: String): String {
        val x = a.trim().toDoubleOrNull()
        val y = b.trim().toDoubleOrNull()
        if (x == null || y == null) return b
        val s = x + y
        return if (s % 1.0 == 0.0) s.toLong().toString() else s.toString()
    }

    /** The shelf a product or list entry belongs to, for grouping the list (from its category key or name). */
    fun shelfOf(categoryKey: String?): Shelf = Shelf.entries.firstOrNull { categoryKey != null && (categoryKey == it.key || categoryKey == "sys:" + it.categoryKey) } ?: Shelf.OTHER

    /** The finance category key a shelf is spent under. */
    enum class Shelf(val key: String, val emoji: String, val categoryKey: String) {
        RICE("rice", "🌾", "groceries"),
        PULSES("pulses", "🫘", "groceries"),
        OIL("oil", "🫒", "groceries"),
        SPICES("spices", "🌶️", "groceries"),
        VEGETABLES("vegetables", "🥬", "groceries"),
        FRUITS("fruits", "🍎", "groceries"),
        FISH("fish", "🐟", "groceries"),
        MEAT("meat", "🍗", "groceries"),
        DAIRY("dairy", "🥛", "groceries"),
        BAKERY("bakery", "🍞", "snacks"),
        DRINKS("drinks", "🧃", "snacks"),
        CLEANING("cleaning", "🧼", "groceries"),
        CARE("care", "🧴", "groceries"),
        BABY("baby", "🍼", "groceries"),
        MEDICINE("medicine", "💊", "medicine"),
        FUEL("fuel", "🔥", "groceries"),
        OTHER("other", "🛒", "groceries"),
    }

    /** Groups list entries by shelf, in shelf order. */
    fun <T> byShelf(items: List<T>, shelf: (T) -> Shelf): List<Pair<Shelf, List<T>>> =
        items.groupBy(shelf).entries.sortedBy { it.key.ordinal }.map { it.key to it.value }

    /** Things the user usually buys again by now (bought at least twice, about the usual gap passed). */
    fun staplesDue(lastBought: Map<String, List<Long>>, onList: Set<String>, now: Long, max: Int = 8): List<String> {
        val day = 86_400_000L
        return lastBought.filterKeys { it.lowercase() !in onList }.mapNotNull { (name, times) ->
            val t = times.sorted()
            if (t.size < 2) return@mapNotNull null
            val gap = (t.last() - t.first()) / (t.size - 1)
            if (gap < day) return@mapNotNull null
            val ratio = (now - t.last()).toDouble() / gap
            if (ratio >= 0.9) name to ratio else null
        }.sortedByDescending { it.second }.map { it.first }.take(max)
    }

    private val CONS = mapOf(
        'ক' to "k", 'খ' to "kh", 'গ' to "g", 'ঘ' to "gh", 'ঙ' to "ng", 'চ' to "ch", 'ছ' to "chh", 'জ' to "j", 'ঝ' to "jh", 'ঞ' to "n",
        'ট' to "t", 'ঠ' to "th", 'ড' to "d", 'ঢ' to "dh", 'ণ' to "n", 'ত' to "t", 'থ' to "th", 'দ' to "d", 'ধ' to "dh", 'ন' to "n",
        'প' to "p", 'ফ' to "f", 'ব' to "b", 'ভ' to "bh", 'ম' to "m", 'য' to "j", 'র' to "r", 'ল' to "l", 'শ' to "sh", 'ষ' to "sh",
        'স' to "s", 'হ' to "h", '\u09DC' to "r", '\u09DD' to "r", '\u09DF' to "y", 'ৎ' to "t", 'ং' to "ng", 'ঃ' to "h", 'ঁ' to "",
        'অ' to "o", 'আ' to "a", 'ই' to "i", 'ঈ' to "i", 'উ' to "u", 'ঊ' to "u", 'ঋ' to "ri", 'এ' to "e", 'ঐ' to "oi", 'ও' to "o", 'ঔ' to "ou",
        'া' to "a", 'ি' to "i", 'ী' to "i", 'ু' to "u", 'ূ' to "u", 'ৃ' to "ri", 'ে' to "e", 'ৈ' to "oi", 'ো' to "o", 'ৌ' to "ou", '্' to "",
    )

    /** Bangla written in English letters, roughly ("পেঁয়াজ" → "peyaj"), for matching what people type in Banglish. */
    fun translit(bn: String): String = buildString {
        // The same letter can be one code point or a letter + nukta; fold to one.
        bn.replace("\u09A1\u09BC", "\u09DC").replace("\u09A2\u09BC", "\u09DD").replace("\u09AF\u09BC", "\u09DF")
            .forEach { c -> append(CONS[c] ?: c.lowercaseChar().toString()) }
    }

    /** The consonants of a Latin word, with common spelling variants folded together ("piyaz", "peyaj" → "pj"). */
    fun skeleton(latin: String): String {
        var t = latin.lowercase()
        listOf("ph" to "f", "sh" to "s", "chh" to "c", "ch" to "c", "kh" to "k", "gh" to "g", "th" to "t", "dh" to "d", "bh" to "b", "jh" to "j", "ng" to "n",
            "z" to "j", "q" to "k", "x" to "ks", "v" to "b", "w" to "").forEach { (a, b) -> t = t.replace(a, b) }
        return t.filter { it in 'a'..'z' && it !in "aeiouyh" }
    }

    /** True when Banglish [typed] (English letters) fits the Bangla [name]: by spelling or by its consonants. */
    fun banglishFits(name: String, typed: String): Boolean {
        val t = typed.trim().lowercase()
        if (t.isEmpty() || t.none { it in 'a'..'z' }) return false
        val words = translit(name).split(' ', '(', ')', '-').filter { it.isNotBlank() }
        if (words.any { it.startsWith(t) }) return true
        val ts = skeleton(t)
        if (ts.length < 2) return false
        return words.any { skeleton(it).startsWith(ts) }
    }

    /** Products whose name matches what is typed (starts-with first, then contains; Bangla or English). */
    fun <T> match(all: List<T>, typed: String, name: (T) -> String, alt: (T) -> String = { "" }, max: Int = 8): List<T> {
        val t = typed.trim().lowercase()
        if (t.isEmpty()) return emptyList()
        // A Banglish word typed in full ("alu", "dim") comes first, then names that start with it, then the rest.
        val exact = if (t.any { it in 'a'..'z' }) all.filter { x -> translit(name(x)).split(' ', '(', ')', '-').any { it == t } } else emptyList()
        val starts = exact + all.filter { it !in exact && (name(it).lowercase().startsWith(t) || alt(it).lowercase().startsWith(t)) }
        val has = all.filter { it !in starts && (name(it).lowercase().contains(t) || alt(it).lowercase().contains(t)) }
        val banglish = if (starts.size + has.size >= max) emptyList() else all.filter { it !in starts && it !in has && banglishFits(name(it), t) }
        return (starts + has + banglish).take(max)
    }
}

/**
 * Everyday things bought in Bangladesh, with their shelf, usual unit and an English name for search. Added once to
 * the Price Book's products, so the bazar list and trips suggest them as you type.
 */
object ProductCatalog {
    data class Entry(val bn: String, val en: String, val shelf: BazarList.Shelf, val unit: String)

    /** What most homes buy every week or two: shown as one-tap chips before anything is typed. */
    val popular: List<String> = listOf(
        "মিনিকেট চাল", "আটা", "মসুর ডাল", "সয়াবিন তেল", "লবণ", "চিনি", "আলু", "পেঁয়াজ", "রসুন", "আদা", "কাঁচা মরিচ", "টমেটো",
        "মুরগির ডিম", "মুরগি (ব্রয়লার)", "রুই মাছ", "তরল দুধ", "পাউরুটি", "চা পাতা", "বিস্কুট", "কলা", "লেবু", "বেগুন",
        "শসা", "গাজর", "লালশাক", "হলুদ গুঁড়া", "মরিচ গুঁড়া", "ধনিয়া গুঁড়া", "গায়ের সাবান", "কাপড় কাচার পাউডার",
        "থালা-বাসন ধোয়ার লিকুইড", "টুথপেস্ট", "শ্যাম্পু", "টিস্যু", "মশার কয়েল", "নুডলস", "মুড়ি", "চিড়া", "দই", "মিনারেল ওয়াটার",
    )

    /** The catalogue entry for a name (Bangla or English), if any. */
    fun find(name: String): Entry? = all.firstOrNull { it.bn.equals(name.trim(), true) || it.en.equals(name.trim(), true) }

    private fun s(shelf: BazarList.Shelf, unit: String, vararg pairs: Pair<String, String>) = pairs.map { Entry(it.first, it.second, shelf, unit) }

    val all: List<Entry> = buildList {
        addAll(s(BazarList.Shelf.RICE, "কেজি",
            "মিনিকেট চাল" to "miniket rice", "নাজিরশাইল চাল" to "nazirshail rice", "আতপ চাল" to "atop rice", "পোলাওয়ের চাল" to "polao rice",
            "বাসমতি চাল" to "basmati rice", "মোটা চাল" to "coarse rice", "আটা" to "atta flour", "ময়দা" to "maida flour", "সুজি" to "semolina",
            "চিড়া" to "chira", "মুড়ি" to "muri puffed rice", "খই" to "khoi", "সেমাই" to "semai vermicelli", "নুডলস" to "noodles", "পাস্তা" to "pasta", "ওটস" to "oats"))
        addAll(s(BazarList.Shelf.PULSES, "কেজি",
            "মসুর ডাল" to "masoor dal lentil", "মুগ ডাল" to "mung dal", "ছোলা" to "chickpea chola", "খেসারি ডাল" to "khesari dal",
            "মাষকলাই ডাল" to "mashkalai dal", "বুটের ডাল" to "chana dal", "অড়হর ডাল" to "arhar dal", "মটর ডাল" to "matar dal"))
        addAll(s(BazarList.Shelf.OIL, "লিটার",
            "সয়াবিন তেল" to "soybean oil", "সরিষার তেল" to "mustard oil", "পাম তেল" to "palm oil", "রাইস ব্রান তেল" to "rice bran oil",
            "সূর্যমুখী তেল" to "sunflower oil", "অলিভ অয়েল" to "olive oil", "ঘি" to "ghee", "ডালডা" to "dalda"))
        addAll(s(BazarList.Shelf.SPICES, "গ্রাম",
            "লবণ" to "salt", "চিনি" to "sugar", "গুড়" to "gur jaggery", "হলুদ গুঁড়া" to "turmeric powder", "মরিচ গুঁড়া" to "chili powder",
            "ধনিয়া গুঁড়া" to "coriander powder", "জিরা" to "cumin", "জিরা গুঁড়া" to "cumin powder", "গরম মসলা" to "garam masala",
            "এলাচ" to "cardamom", "দারুচিনি" to "cinnamon", "লবঙ্গ" to "clove", "তেজপাতা" to "bay leaf", "শুকনা মরিচ" to "dry chili",
            "কালোজিরা" to "black cumin", "মেথি" to "fenugreek", "পাঁচফোড়ন" to "panch phoron", "গোলমরিচ" to "black pepper",
            "মাংসের মসলা" to "meat masala", "মাছের মসলা" to "fish masala", "বিরিয়ানি মসলা" to "biryani masala", "সরিষা" to "mustard seed",
            "আদা বাটা" to "ginger paste", "রসুন বাটা" to "garlic paste", "টমেটো সস" to "tomato sauce", "সয়া সস" to "soy sauce", "ভিনেগার" to "vinegar"))
        addAll(s(BazarList.Shelf.VEGETABLES, "কেজি",
            "আলু" to "potato", "পেঁয়াজ" to "onion", "রসুন" to "garlic", "আদা" to "ginger", "কাঁচা মরিচ" to "green chili", "টমেটো" to "tomato",
            "বেগুন" to "eggplant brinjal", "পটল" to "potol pointed gourd", "ঢেঁড়স" to "okra", "লাউ" to "bottle gourd", "মিষ্টি কুমড়া" to "pumpkin",
            "করলা" to "bitter gourd", "শসা" to "cucumber", "গাজর" to "carrot", "ফুলকপি" to "cauliflower", "বাঁধাকপি" to "cabbage", "মুলা" to "radish",
            "শিম" to "bean", "বরবটি" to "long bean", "পেঁপে" to "papaya green", "কাঁচকলা" to "green banana", "ঝিঙা" to "ridge gourd",
            "চিচিঙ্গা" to "snake gourd", "কচু" to "taro", "লালশাক" to "red spinach", "পালংশাক" to "spinach", "পুঁইশাক" to "malabar spinach",
            "কলমিশাক" to "water spinach", "ডাটা" to "data stem", "ধনেপাতা" to "coriander leaves", "পুদিনা পাতা" to "mint", "লেবু" to "lemon",
            "ক্যাপসিকাম" to "capsicum", "মটরশুঁটি" to "green peas", "মিষ্টি আলু" to "sweet potato", "ব্রকলি" to "broccoli"))
        addAll(s(BazarList.Shelf.FRUITS, "কেজি",
            "কলা" to "banana", "আপেল" to "apple", "কমলা" to "orange", "মাল্টা" to "malta", "আম" to "mango", "পেয়ারা" to "guava",
            "আঙুর" to "grapes", "ডালিম" to "pomegranate", "তরমুজ" to "watermelon", "পেঁপে (পাকা)" to "ripe papaya", "আনারস" to "pineapple",
            "লিচু" to "lychee", "কাঁঠাল" to "jackfruit", "খেজুর" to "dates", "নারকেল" to "coconut", "জাম্বুরা" to "pomelo", "বেদানা" to "bedana"))
        addAll(s(BazarList.Shelf.FISH, "কেজি",
            "রুই মাছ" to "rui fish", "কাতলা মাছ" to "katla fish", "ইলিশ মাছ" to "hilsa ilish", "পাঙ্গাস মাছ" to "pangas fish",
            "তেলাপিয়া মাছ" to "tilapia", "চিংড়ি মাছ" to "shrimp prawn", "শিং মাছ" to "shing fish", "মাগুর মাছ" to "magur fish",
            "কৈ মাছ" to "koi fish", "পাবদা মাছ" to "pabda fish", "টেংরা মাছ" to "tengra fish", "মলা মাছ" to "mola fish",
            "পুঁটি মাছ" to "puti fish", "বোয়াল মাছ" to "boal fish", "শোল মাছ" to "shol fish", "লইট্টা মাছ" to "loitta fish",
            "রূপচাঁদা মাছ" to "pomfret", "শুটকি" to "dried fish", "কাঁচকি মাছ" to "kachki fish"))
        addAll(s(BazarList.Shelf.MEAT, "কেজি",
            "মুরগি (ব্রয়লার)" to "broiler chicken", "দেশি মুরগি" to "deshi chicken", "সোনালি মুরগি" to "sonali chicken", "গরুর মাংস" to "beef",
            "খাসির মাংস" to "mutton goat", "হাঁস" to "duck", "কবুতর" to "pigeon", "মুরগির ডিম" to "chicken eggs", "হাঁসের ডিম" to "duck eggs",
            "কোয়েলের ডিম" to "quail eggs", "মুরগির কলিজা" to "chicken liver"))
        addAll(s(BazarList.Shelf.DAIRY, "লিটার",
            "তরল দুধ" to "liquid milk", "গুঁড়া দুধ" to "milk powder", "দই" to "doi yogurt", "মিষ্টি দই" to "sweet doi", "পনির" to "cheese paneer",
            "মাখন" to "butter", "কনডেন্সড মিল্ক" to "condensed milk", "ছানা" to "chhana"))
        addAll(s(BazarList.Shelf.BAKERY, "প্যাকেট",
            "পাউরুটি" to "bread", "বনরুটি" to "bun", "বিস্কুট" to "biscuit", "টোস্ট" to "toast rusk", "কেক" to "cake", "চানাচুর" to "chanachur",
            "চিপস" to "chips", "জ্যাম" to "jam", "জেলি" to "jelly", "মধু" to "honey", "চকলেট" to "chocolate", "কর্নফ্লেক্স" to "cornflakes"))
        addAll(s(BazarList.Shelf.DRINKS, "প্যাকেট",
            "চা পাতা" to "tea leaves", "কফি" to "coffee", "গ্রিন টি" to "green tea", "মিনারেল ওয়াটার" to "mineral water", "জুস" to "juice",
            "কোমল পানীয়" to "soft drink", "হরলিক্স" to "horlicks", "স্যালাইন" to "saline ors", "ট্যাং" to "tang"))
        addAll(s(BazarList.Shelf.CLEANING, "পিস",
            "কাপড় কাচার পাউডার" to "detergent powder", "কাপড় কাচার সাবান" to "laundry soap", "থালা-বাসন ধোয়ার লিকুইড" to "dishwashing liquid",
            "ভিম বার" to "vim bar dish soap", "টয়লেট ক্লিনার" to "toilet cleaner", "ফ্লোর ক্লিনার" to "floor cleaner", "গ্লাস ক্লিনার" to "glass cleaner",
            "ব্লিচিং পাউডার" to "bleaching powder", "স্যাভলন" to "savlon antiseptic", "হ্যান্ডওয়াশ" to "handwash", "টিস্যু" to "tissue",
            "টয়লেট টিস্যু" to "toilet paper", "মশার কয়েল" to "mosquito coil", "অ্যারোসল" to "aerosol spray", "ময়লার ব্যাগ" to "garbage bag",
            "ঝাড়ু" to "broom", "স্পঞ্জ" to "sponge", "ম্যাচ" to "matchbox", "মোমবাতি" to "candle"))
        addAll(s(BazarList.Shelf.CARE, "পিস",
            "গায়ের সাবান" to "bath soap", "শ্যাম্পু" to "shampoo", "টুথপেস্ট" to "toothpaste", "টুথব্রাশ" to "toothbrush", "নারকেল তেল" to "coconut hair oil",
            "লোশন" to "lotion", "ফেসওয়াশ" to "face wash", "শেভিং ক্রিম" to "shaving cream", "রেজার" to "razor", "ডিওডোরেন্ট" to "deodorant",
            "স্যানিটারি ন্যাপকিন" to "sanitary napkin", "পেট্রোলিয়াম জেলি" to "petroleum jelly", "সানস্ক্রিন" to "sunscreen"))
        addAll(s(BazarList.Shelf.BABY, "প্যাকেট",
            "ডায়াপার" to "diaper", "বেবি ওয়াইপস" to "baby wipes", "শিশুর দুধ" to "baby formula", "সেরেলাক" to "cerelac", "বেবি লোশন" to "baby lotion",
            "বেবি সোপ" to "baby soap", "বেবি অয়েল" to "baby oil"))
        addAll(s(BazarList.Shelf.MEDICINE, "পাতা",
            "প্যারাসিটামল" to "paracetamol napa", "নাপা" to "napa", "নাপা এক্সট্রা" to "napa extra", "সেকলো" to "seclo omeprazole",
            "অ্যান্টাসিড" to "antacid", "হিস্টাসিন" to "histacin antihistamine", "ওরস্যালাইন" to "orsaline", "ব্যান্ডেজ" to "bandage",
            "তুলা" to "cotton", "ডেটল" to "dettol", "ভিটামিন সি" to "vitamin c", "ক্যালসিয়াম ট্যাবলেট" to "calcium tablet", "গ্যাস্ট্রিকের ঔষধ" to "gastric medicine",
            "কাশির সিরাপ" to "cough syrup", "থার্মোমিটার" to "thermometer"))
        addAll(s(BazarList.Shelf.VEGETABLES, "কেজি",
            "ধুন্দল" to "dhundol sponge gourd", "কাঁকরোল" to "kakrol spiny gourd", "সজনে ডাটা" to "drumstick sojne", "লাউশাক" to "gourd leaves",
            "কুমড়া শাক" to "pumpkin leaves", "মুলাশাক" to "radish leaves", "কচুর লতি" to "kochur loti", "ওলকপি" to "kohlrabi", "শালগম" to "turnip",
            "বিট" to "beetroot", "মাশরুম" to "mushroom", "কাঁচা হলুদ" to "raw turmeric", "লেটুস" to "lettuce", "ধনেপাতা (আঁটি)" to "coriander bunch"))
        addAll(s(BazarList.Shelf.FRUITS, "কেজি",
            "আমড়া" to "amra hog plum", "জাম" to "jam black plum", "বরই" to "boroi jujube", "সফেদা" to "sofeda sapodilla", "নাশপাতি" to "pear",
            "কিউই" to "kiwi", "স্ট্রবেরি" to "strawberry", "জলপাই" to "olive jolpai", "কামরাঙা" to "star fruit", "আতা" to "custard apple"))
        addAll(s(BazarList.Shelf.FISH, "কেজি",
            "বাইলা মাছ" to "baila fish", "চাপিলা মাছ" to "chapila fish", "কোরাল মাছ" to "coral sea bass", "মৃগেল মাছ" to "mrigal fish",
            "কার্প মাছ" to "carp fish", "বাটা মাছ" to "bata fish", "আইড় মাছ" to "air fish", "চিতল মাছ" to "chitol fish", "কাঁকড়া" to "crab"))
        addAll(s(BazarList.Shelf.MEAT, "কেজি",
            "গরুর কলিজা" to "beef liver", "মুরগির গিলা-কলিজা" to "chicken giblets", "গরুর হাড় (নলি)" to "beef bone", "মুরগির পা" to "chicken feet", "সসেজ" to "sausage"))
        addAll(s(BazarList.Shelf.DAIRY, "লিটার",
            "মাঠা / ঘোল" to "matha buttermilk", "লাবাং" to "labang", "চকলেট মিল্ক" to "chocolate milk", "চিজ স্লাইস" to "cheese slice"))
        addAll(s(BazarList.Shelf.BAKERY, "প্যাকেট",
            "নিমকি" to "nimki", "পাপড়" to "papad", "ড্রাই কেক" to "dry cake", "বাকরখানি" to "bakarkhani", "পরোটা (ফ্রোজেন)" to "frozen paratha",
            "সিঙ্গারা (ফ্রোজেন)" to "frozen singara", "চিকেন নাগেটস" to "chicken nuggets", "মেয়োনিজ" to "mayonnaise"))
        addAll(s(BazarList.Shelf.CLEANING, "পিস",
            "লাইজল" to "lysol floor cleaner", "হারপিক" to "harpic", "নেপথলিন" to "naphthalene balls", "মশারি" to "mosquito net", "ইঁদুরের ওষুধ" to "rat poison",
            "তেলাপোকার ওষুধ" to "cockroach killer", "এয়ার ফ্রেশনার" to "air freshener", "কাপড়ের ক্লিপ" to "cloth clips"))
        addAll(s(BazarList.Shelf.CARE, "পিস",
            "নেইল কাটার" to "nail cutter", "কটন বাড" to "cotton buds", "চিরুনি" to "comb", "হেয়ার জেল" to "hair gel", "লিপজেল" to "lip gel",
            "মেহেদি" to "mehedi henna", "আফটার শেভ" to "after shave", "মাউথওয়াশ" to "mouthwash"))
        addAll(s(BazarList.Shelf.BABY, "প্যাকেট",
            "ফিডার" to "feeding bottle", "বেবি পাউডার" to "baby powder", "বেবি শ্যাম্পু" to "baby shampoo", "নিপল" to "nipple teat"))
        addAll(s(BazarList.Shelf.OTHER, "পিস",
            "খাতা" to "khata notebook", "কলম" to "pen kolom", "পেন্সিল" to "pencil", "এ৪ কাগজ" to "a4 paper", "স্কচটেপ" to "tape",
            "সুই-সুতা" to "needle thread", "তালা" to "lock", "ছাতা" to "umbrella", "বালতি" to "bucket", "মগ" to "mug", "প্লাস্টিকের বক্স" to "plastic box",
            "অ্যালুমিনিয়াম ফয়েল" to "aluminium foil", "ক্লিং ফিল্ম" to "cling film", "জিপার ব্যাগ" to "zipper bag", "এক্সটেনশন কর্ড" to "extension cord"))
        addAll(s(BazarList.Shelf.FUEL, "পিস",
            "এলপি গ্যাস সিলিন্ডার" to "lpg gas cylinder", "কেরোসিন" to "kerosene", "বিদ্যুৎ রিচার্জ" to "electricity recharge", "ব্যাটারি" to "battery", "লাইট বাল্ব" to "light bulb",
            "মোবাইল রিচার্জ" to "mobile recharge", "গ্যাস বিল" to "gas bill", "পানির জার (২০ লিটার)" to "water jar"))
    }
}
