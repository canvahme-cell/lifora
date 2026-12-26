package com.lifora.core.ai

/** Invented long lists, as of someone who has used the app for a year. LIFORA_AI_LONG=1 gives them to the live tests, =all sends them whole. */
internal object LongLists {
    private val people = "জাহাঙ্গীর আলম,নাসরিন আক্তার,তানভীর,মিজান সাহেব,শফিক ভাই,রুবেল,Shamim,ফারজানা,মোস্তফা,আনোয়ার হোসেন,সালমা,হাবিব,ইকবাল,Mahmud,নুরুল,কামাল,জসিম,বেলাল,হারুন,লতিফ,মনির,সেলিম,আরিফ,Sohel,পারভেজ,রাশেদ,তুহিন,শাহীন,বাবুল,মজিদ,Nayeem,ইমরান,সাব্বির,রিফাত,মামুন,Jewel".split(",")
    private val projects = "Lifora,নীলকুঠি মেরামত,Supabase Blog,দোকানের অ্যাপ,Boutique Site,গ্রামের বাড়ি,ছাদ বাগান,English Course,ঈদ কালেকশন,YouTube Channel,নতুন শোরুম,পুকুর লিজ,Portfolio,হজের প্রস্তুতি,গাড়ি কেনা,পাইকারি অনলাইন,Freelance Canada,মায়ের চিকিৎসা,ছেলের ভর্তি,জমির মামলা".split(",")
    private val more = "মদিনা স্টোর,আল আমিন ট্রেডার্স,Green Valley,দারাজ,চালডাল,Foodpanda,Pathao,রকমারি,সেকলো,নাপা,Napa Extra,ফেক্সো,সার্জেল,ডাচ বাংলা,Grameenphone,তিতাস,ডেসকো,Hostinger,Namecheap,GitHub,Supabase,Canva,OpenRouter,Gemini,Claude,ফিগমা,নোশন,Facebook Page,Gmail Office,Ubuntu Server,Router Home,bKash Merchant".split(",")
    val skills = listOf(
        "দিনের সারাংশ: দিন কেমন গেল জানতে চাইলে", "দোকান বন্ধ: দোকান বন্ধ বললে বিক্রি আর খরচের হিসাব", "সাপ্তাহিক হিসাব: সপ্তাহ শেষে", "কাজের পরিকল্পনা: কাল কী করব জানতে চাইলে", "বাকির তালিকা: কার কাছে কত পাওনা", "ওষুধের খোঁজ: মায়ের ওষুধ নিয়ে কিছু বললে",
        "বাজারের ফর্দ: বাজারে যাওয়ার আগে", "সকালের শুরু: সকালে ঘুম থেকে উঠলে", "ভ্রমণের প্রস্তুতি: কোথাও যাওয়ার আগে", "মাস শেষের হিসাব: মাস শেষ হলে", "ক্লায়েন্টের আপডেট: ক্লায়েন্টকে কাজের খবর দিতে", "পাইকারের বিল: মাল কেনার পর", "রোজার রুটিন: রমজানে", "পড়ার সময়: ছেলের পড়া নিয়ে", "গাড়ির যত্ন: সার্ভিসিংয়ের কথায়", "ব্লগের লেখা: ব্লগ লিখতে চাইলে",
    ).mapIndexed { i, s -> "s${i + 1}" to s }.toMap()

    /** Today as the talks of the tests have it. */
    const val GLANCE = """Today 2026-12-24: 1 tasks open, 2 finished; spent 1430.00 BDT, received 12500.00 BDT
Today, open: 1
[[record:t3]] মায়ের প্রেসারের ওষুধ কেনা · 12-24 21:00
Today, finished: 2
[[record:t1]] দোকানের ভাড়া দেওয়া · 12-24 11:10
[[record:t2]] সুমনকে ফোন · 12-24 16:00
Yesterday 2026-12-23: 0 tasks open, 0 finished; spent 0.00 BDT, received 0.00 BDT
Late from before yesterday, still open (name these too when they ask what is left): 1
[[record:t4]] কারেন্ট বিল দেওয়া · 12-22 10:00"""

    val on: Boolean = System.getenv("LIFORA_AI_LONG") != null
    val whole: Boolean = System.getenv("LIFORA_AI_LONG") == "all"

    fun lists(l: Understanding.Lists) = if (!on) l else Understanding.Lists(l.accounts, l.businesses, l.categories, l.people + people, projects.mapIndexed { i, p -> "p${i + 1}" to Understanding.Lists.Named("id-$p", p) }.toMap())
    val names: List<String> get() = if (on) (listOf("Lifora") + projects + people + more).distinct() else listOf("Lifora")

    fun find(l: com.lifora.core.model.smart.AiLook, lists: Understanding.Lists): String? = if (l.tool.trim() in setOf("find_name", "list_skills")) lists.find(l, names, if (on) skills else emptyMap()) else null
}
