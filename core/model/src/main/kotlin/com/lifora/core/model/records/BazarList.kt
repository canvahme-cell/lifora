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

    /** Products whose name matches what is typed (starts-with first, then contains; Bangla or English). */
    fun <T> match(all: List<T>, typed: String, name: (T) -> String, alt: (T) -> String = { "" }, max: Int = 8): List<T> {
        val t = typed.trim().lowercase()
        if (t.isEmpty()) return emptyList()
        val starts = all.filter { name(it).lowercase().startsWith(t) || alt(it).lowercase().startsWith(t) }
        val has = all.filter { it !in starts && (name(it).lowercase().contains(t) || alt(it).lowercase().contains(t)) }
        return (starts + has).take(max)
    }
}

/**
 * Everyday things bought in Bangladesh, with their shelf, usual unit and an English name for search. Added once to
 * the Price Book's products, so the bazar list and trips suggest them as you type.
 */
object ProductCatalog {
    data class Entry(val bn: String, val en: String, val shelf: BazarList.Shelf, val unit: String)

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
        addAll(s(BazarList.Shelf.FUEL, "পিস",
            "এলপি গ্যাস সিলিন্ডার" to "lpg gas cylinder", "কেরোসিন" to "kerosene", "বিদ্যুৎ রিচার্জ" to "electricity recharge", "ব্যাটারি" to "battery", "লাইট বাল্ব" to "light bulb"))
    }
}
