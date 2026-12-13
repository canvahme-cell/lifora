package com.lifora.core.model.records

/**
 * One part of a dua or zikr: the Arabic, how to say it (in Bangla letters), what it means, and how many times.
 * A zikr after salah, for example, has three parts (33 + 33 + 34).
 */
data class DuaStep(val arabic: String, val say: String, val count: Int = 1)

/**
 * A masnun dua or zikr: [steps] are said in order. [when] groups it (MORNING_EVENING, SALAH, SLEEP, DAILY, …).
 * [source] names the hadith collections and numbers (or the Quran) it comes from; numbers follow the common printed
 * numbering (Bukhari / Muslim as in Fath al-Bari / Abdul Baqi). Always check with a scholar you trust.
 */
data class Dua(
    val id: String,
    val group: String,
    val titleBn: String,
    val titleEn: String,
    val steps: List<DuaStep>,
    val meaningBn: String,
    val meaningEn: String,
    val source: String,
    val virtueBn: String = "",
    val virtueEn: String = "",
    /** Suggested times for the habit made from it. */
    val times: List<String> = emptyList(),
) {
    val total: Int get() = steps.sumOf { it.count }

    /** The part being said at [count] (how many said so far), and how many of that part are done. */
    fun stepAt(count: Int): Pair<DuaStep, Int> {
        var left = count
        steps.forEach { s -> if (left < s.count) return s to left; left -= s.count }
        return steps.last() to steps.last().count
    }
}

object DuaGroups {
    const val MORNING_EVENING = "MORNING_EVENING"
    const val SALAH = "SALAH"
    const val SLEEP = "SLEEP"
    const val DAILY = "DAILY"
    const val HOME = "HOME"
    const val FOOD = "FOOD"
    const val MOSQUE = "MOSQUE"
    const val TRAVEL = "TRAVEL"
    const val WUDU = "WUDU"
    const val DRESS = "DRESS"
    const val DISTRESS = "DISTRESS"
    const val ILLNESS = "ILLNESS"
    const val FORGIVENESS = "FORGIVENESS"
    const val SOCIAL = "SOCIAL"
    const val FAMILY = "FAMILY"
    const val QURAN = "QURAN"
    const val WEATHER = "WEATHER"
    val all = listOf(MORNING_EVENING, SALAH, SLEEP, DAILY, QURAN, DISTRESS, FORGIVENESS, ILLNESS, FAMILY, SOCIAL, WUDU, FOOD, DRESS, HOME, MOSQUE, TRAVEL, WEATHER)
}

object DuaLibrary {
    private const val IKHLAS = "قُلْ هُوَ اللَّهُ أَحَدٌ ۝ اللَّهُ الصَّمَدُ ۝ لَمْ يَلِدْ وَلَمْ يُولَدْ ۝ وَلَمْ يَكُن لَّهُ كُفُوًا أَحَدٌ"
    private const val FALAQ = "قُلْ أَعُوذُ بِرَبِّ الْفَلَقِ ۝ مِن شَرِّ مَا خَلَقَ ۝ وَمِن شَرِّ غَاسِقٍ إِذَا وَقَبَ ۝ وَمِن شَرِّ النَّفَّاثَاتِ فِي الْعُقَدِ ۝ وَمِن شَرِّ حَاسِدٍ إِذَا حَسَدَ"
    private const val NAS = "قُلْ أَعُوذُ بِرَبِّ النَّاسِ ۝ مَلِكِ النَّاسِ ۝ إِلَٰهِ النَّاسِ ۝ مِن شَرِّ الْوَسْوَاسِ الْخَنَّاسِ ۝ الَّذِي يُوَسْوِسُ فِي صُدُورِ النَّاسِ ۝ مِنَ الْجِنَّةِ وَالنَّاسِ"
    private const val KURSI = "اللَّهُ لَا إِلَٰهَ إِلَّا هُوَ الْحَيُّ الْقَيُّومُ ۚ لَا تَأْخُذُهُ سِنَةٌ وَلَا نَوْمٌ ۚ لَّهُ مَا فِي السَّمَاوَاتِ وَمَا فِي الْأَرْضِ ۗ مَن ذَا الَّذِي يَشْفَعُ عِندَهُ إِلَّا بِإِذْنِهِ ۚ يَعْلَمُ مَا بَيْنَ أَيْدِيهِمْ وَمَا خَلْفَهُمْ ۖ وَلَا يُحِيطُونَ بِشَيْءٍ مِّنْ عِلْمِهِ إِلَّا بِمَا شَاءَ ۚ وَسِعَ كُرْسِيُّهُ السَّمَاوَاتِ وَالْأَرْضَ ۖ وَلَا يَئُودُهُ حِفْظُهُمَا ۚ وَهُوَ الْعَلِيُّ الْعَظِيمُ"
    private const val KURSI_SAY = "আল্লাহু লা ইলাহা ইল্লা হুয়াল হাইয়্যুল কাইয়্যুম, লা তা'খুযুহু সিনাতুঁও ওয়ালা নাউম, লাহু মা ফিস সামাওয়াতি ওয়ামা ফিল আরদ, মান যাল্লাযী ইয়াশফাউ ইনদাহু ইল্লা বিইযনিহ, ইয়া'লামু মা বাইনা আইদীহিম ওয়ামা খালফাহুম, ওয়ালা ইউহীতূনা বিশাইইম মিন ইলমিহী ইল্লা বিমা শা-আ, ওয়াসিআ কুরসিইয়্যুহুস সামাওয়াতি ওয়াল আরদ, ওয়ালা ইয়াউদুহু হিফযুহুমা, ওয়া হুয়াল আলিইয়্যুল আযীম"

    private val base: List<Dua> = listOf(
        Dua(
            "sayyidul_istighfar", DuaGroups.MORNING_EVENING, "সাইয়্যিদুল ইস্তিগফার", "Sayyidul Istighfar",
            listOf(DuaStep(
                "اللَّهُمَّ أَنْتَ رَبِّي لَا إِلَهَ إِلَّا أَنْتَ، خَلَقْتَنِي وَأَنَا عَبْدُكَ، وَأَنَا عَلَى عَهْدِكَ وَوَعْدِكَ مَا اسْتَطَعْتُ، أَعُوذُ بِكَ مِنْ شَرِّ مَا صَنَعْتُ، أَبُوءُ لَكَ بِنِعْمَتِكَ عَلَيَّ، وَأَبُوءُ لَكَ بِذَنْبِي فَاغْفِرْ لِي، فَإِنَّهُ لَا يَغْفِرُ الذُّنُوبَ إِلَّا أَنْتَ",
                "আল্লাহুম্মা আনতা রাব্বী, লা ইলাহা ইল্লা আনতা, খালাকতানী ওয়া আনা আবদুকা, ওয়া আনা আলা আহদিকা ওয়া ওয়া'দিকা মাসতাতা'তু, আঊযু বিকা মিন শাররি মা সানা'তু, আবূউ লাকা বিনি'মাতিকা আলাইয়্যা, ওয়া আবূউ লাকা বিযাম্বী, ফাগফিরলী, ফাইন্নাহু লা ইয়াগফিরুয যুনূবা ইল্লা আনতা",
            )),
            "হে আল্লাহ! তুমি আমার রব, তুমি ছাড়া কোনো ইলাহ নেই। তুমি আমাকে সৃষ্টি করেছ, আমি তোমার বান্দা। আমি সাধ্যমতো তোমার সাথে করা অঙ্গীকার ও প্রতিশ্রুতির উপর আছি। আমি যা করেছি তার অনিষ্ট থেকে তোমার আশ্রয় চাই। আমার উপর তোমার নিয়ামত স্বীকার করছি, আর আমার গুনাহও স্বীকার করছি। অতএব আমাকে ক্ষমা করো, কারণ তুমি ছাড়া কেউ গুনাহ ক্ষমা করতে পারে না।",
            "O Allah, You are my Lord; there is no god but You. You created me and I am Your servant, and I keep Your covenant and promise as far as I can. I seek refuge in You from the evil of what I have done. I acknowledge Your favour upon me and I acknowledge my sin, so forgive me, for none forgives sins but You.",
            "সহীহ বুখারী ৬৩০৬", "দৃঢ় বিশ্বাসের সাথে দিনে পড়ে সন্ধ্যার আগে মারা গেলে, বা রাতে পড়ে সকালের আগে মারা গেলে জান্নাতী।",
            "Whoever says it with conviction in the day and dies before evening, or at night and dies before morning, is of the people of Paradise.",
            listOf("06:30", "18:30"),
        ),
        Dua(
            "tasbih_after_salah", DuaGroups.SALAH, "সালাতের পর তাসবীহ (৩৩-৩৩-৩৩ + ১)", "Tasbih after salah (33-33-33 + 1)",
            listOf(
                DuaStep("سُبْحَانَ اللَّهِ", "সুবহানাল্লাহ", 33),
                DuaStep("الْحَمْدُ لِلَّهِ", "আলহামদুলিল্লাহ", 33),
                DuaStep("اللَّهُ أَكْبَرُ", "আল্লাহু আকবার", 33),
                DuaStep("لَا إِلَهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ", "লা ইলাহা ইল্লাল্লাহু ওয়াহদাহু লা শারীকা লাহু, লাহুল মুলকু ওয়া লাহুল হামদু, ওয়া হুয়া আলা কুল্লি শাইয়িন কাদীর", 1),
            ),
            "আল্লাহ পবিত্র; সব প্রশংসা আল্লাহর; আল্লাহ সবচেয়ে বড়। আল্লাহ ছাড়া কোনো ইলাহ নেই, তিনি একক, তাঁর কোনো শরীক নেই; রাজত্ব তাঁরই, প্রশংসা তাঁরই, তিনি সব কিছুর উপর ক্ষমতাবান।",
            "Glory be to Allah; praise be to Allah; Allah is the Greatest. There is no god but Allah alone, without partner; His is the dominion and His the praise, and He has power over all things.",
            "সহীহ মুসলিম ৫৯৭", "সমুদ্রের ফেনা পরিমাণ গুনাহ হলেও ক্ষমা করা হয়।", "Sins are forgiven even if they are like the foam of the sea.",
        ),
        Dua(
            "tasbih_34", DuaGroups.SALAH, "সালাতের পর তাসবীহ (৩৩-৩৩-৩৪)", "Tasbih after salah (33-33-34)",
            listOf(
                DuaStep("سُبْحَانَ اللَّهِ", "সুবহানাল্লাহ", 33),
                DuaStep("الْحَمْدُ لِلَّهِ", "আলহামদুলিল্লাহ", 33),
                DuaStep("اللَّهُ أَكْبَرُ", "আল্লাহু আকবার", 34),
            ),
            "আল্লাহ পবিত্র; সব প্রশংসা আল্লাহর; আল্লাহ সবচেয়ে বড়।", "Glory be to Allah; praise be to Allah; Allah is the Greatest.",
            "সহীহ মুসলিম ৫৯৬",
        ),
        Dua(
            "ayatul_kursi_salah", DuaGroups.SALAH, "প্রতি সালাতের পর আয়াতুল কুরসী", "Ayatul Kursi after each salah",
            listOf(DuaStep(KURSI, KURSI_SAY)),
            "আল্লাহ, তিনি ছাড়া কোনো ইলাহ নেই, তিনি চিরঞ্জীব, সবকিছুর ধারক। তাঁকে তন্দ্রা ও নিদ্রা স্পর্শ করে না। আসমান ও জমিনে যা আছে সব তাঁরই। … তাঁর কুরসী আসমান ও জমিন পরিব্যাপ্ত, এ দুটির রক্ষণাবেক্ষণ তাঁকে ক্লান্ত করে না; তিনি সর্বোচ্চ, মহান। (সূরা বাকারা ২:২৫৫)",
            "Allah — there is no god but He, the Ever-Living, the Sustainer of all. Neither drowsiness nor sleep overtakes Him. To Him belongs all in the heavens and the earth… His Kursi extends over the heavens and the earth, and guarding them does not tire Him; He is the Most High, the Most Great. (Al-Baqarah 2:255)",
            "আল-কুরআন ২:২৫৫; সুনানে নাসাঈ আল-কুবরা ৯৯২৮", "সালাতের পর পড়লে জান্নাতে যেতে মৃত্যু ছাড়া কোনো বাধা থাকে না।",
            "Nothing but death stands between the one who reads it after each prayer and Paradise.",
        ),
        Dua(
            "three_quls", DuaGroups.MORNING_EVENING, "তিন কুল (ইখলাস, ফালাক, নাস) — ৩ বার", "The three Quls — 3 times",
            listOf(
                DuaStep(IKHLAS, "কুল হুওয়াল্লাহু আহাদ, আল্লাহুস সামাদ, লাম ইয়ালিদ ওয়ালাম ইউলাদ, ওয়ালাম ইয়াকুল্লাহু কুফুওয়ান আহাদ", 3),
                DuaStep(FALAQ, "কুল আঊযু বিরাব্বিল ফালাক, মিন শাররি মা খালাক, ওয়া মিন শাররি গাসিকিন ইযা ওয়াকাব, ওয়া মিন শাররিন নাফফাসাতি ফিল উকাদ, ওয়া মিন শাররি হাসিদিন ইযা হাসাদ", 3),
                DuaStep(NAS, "কুল আঊযু বিরাব্বিন নাস, মালিকিন নাস, ইলাহিন নাস, মিন শাররিল ওয়াসওয়াসিল খান্নাস, আল্লাযী ইউওয়াসউইসু ফী সুদূরিন নাস, মিনাল জিন্নাতি ওয়ান নাস", 3),
            ),
            "সূরা ইখলাস, ফালাক ও নাস — আল্লাহর একত্ব এবং সৃষ্টির অনিষ্ট, অন্ধকার, জাদু, হিংসা ও কুমন্ত্রণা থেকে আশ্রয়।",
            "Surahs Al-Ikhlas, Al-Falaq and An-Nas — the oneness of Allah, and refuge from the evil of creation, darkness, magic, envy and whispering.",
            "সুনানে আবু দাউদ ৫০৮২; জামে তিরমিযী ৩৫৭৫", "সকাল-সন্ধ্যা তিনবার পড়লে সব কিছুর জন্য যথেষ্ট হয়।", "Said three times morning and evening, they suffice you against everything.",
            listOf("06:30", "18:30"),
        ),
        Dua(
            "bismillah_la_yadurru", DuaGroups.MORNING_EVENING, "বিসমিল্লাহিল্লাযী লা ইয়াদুররু — ৩ বার", "Bismillahilladhi la yadurru — 3 times",
            listOf(DuaStep(
                "بِسْمِ اللَّهِ الَّذِي لَا يَضُرُّ مَعَ اسْمِهِ شَيْءٌ فِي الْأَرْضِ وَلَا فِي السَّمَاءِ وَهُوَ السَّمِيعُ الْعَلِيمُ",
                "বিসমিল্লাহিল্লাযী লা ইয়াদুররু মাআসমিহী শাইউন ফিল আরদি ওয়ালা ফিস সামা-ই, ওয়া হুয়াস সামীউল আলীম", 3,
            )),
            "আল্লাহর নামে, যাঁর নামের সাথে আসমান ও জমিনে কোনো কিছুই ক্ষতি করতে পারে না; তিনি সর্বশ্রোতা, সর্বজ্ঞ।",
            "In the name of Allah, with whose name nothing on earth or in the heaven can cause harm, and He is the All-Hearing, the All-Knowing.",
            "সুনানে আবু দাউদ ৫০৮৮; জামে তিরমিযী ৩৩৮৮", "সকাল-সন্ধ্যা তিনবার পড়লে কোনো কিছু ক্ষতি করবে না।", "Said three times morning and evening, nothing will harm him.",
            listOf("06:30", "18:30"),
        ),
        Dua(
            "hasbiyallah", DuaGroups.MORNING_EVENING, "হাসবিয়াল্লাহু — ৭ বার", "Hasbiyallahu — 7 times",
            listOf(DuaStep(
                "حَسْبِيَ اللَّهُ لَا إِلَهَ إِلَّا هُوَ عَلَيْهِ تَوَكَّلْتُ وَهُوَ رَبُّ الْعَرْشِ الْعَظِيمِ",
                "হাসবিয়াল্লাহু লা ইলাহা ইল্লা হুয়া, আলাইহি তাওয়াক্কালতু, ওয়া হুয়া রাব্বুল আরশিল আযীম", 7,
            )),
            "আল্লাহই আমার জন্য যথেষ্ট, তিনি ছাড়া কোনো ইলাহ নেই; তাঁরই উপর ভরসা করি, তিনি মহান আরশের রব।",
            "Allah is sufficient for me; there is no god but He. In Him I put my trust, and He is the Lord of the Mighty Throne.",
            "আল-কুরআন ৯:১২৯; সুনানে আবু দাউদ ৫০৮১ (সনদ নিয়ে মতভেদ আছে)", "সকাল-সন্ধ্যা সাতবার পড়লে দুনিয়া-আখিরাতের চিন্তায় আল্লাহ যথেষ্ট হন।",
            "Said seven times morning and evening, Allah suffices him in what worries him.", listOf("06:30", "18:30"),
        ),
        Dua(
            "subhanallah_bihamdihi", DuaGroups.DAILY, "সুবহানাল্লাহি ওয়া বিহামদিহী — ১০০ বার", "SubhanAllahi wa bihamdihi — 100 times",
            listOf(DuaStep("سُبْحَانَ اللَّهِ وَبِحَمْدِهِ", "সুবহানাল্লাহি ওয়া বিহামদিহী", 100)),
            "আল্লাহ পবিত্র এবং সব প্রশংসা তাঁরই।", "Glory be to Allah and praise be to Him.",
            "সহীহ বুখারী ৬৪০৫; সহীহ মুসলিম ২৬৯১", "দিনে একশবার পড়লে সমুদ্রের ফেনা পরিমাণ গুনাহ হলেও মাফ হয়।", "Said a hundred times a day, sins are wiped away even if like the foam of the sea.",
        ),
        Dua(
            "tahlil_100", DuaGroups.DAILY, "লা ইলাহা ইল্লাল্লাহু ওয়াহদাহু — ১০০ বার", "La ilaha illallahu wahdahu — 100 times",
            listOf(DuaStep(
                "لَا إِلَهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ",
                "লা ইলাহা ইল্লাল্লাহু ওয়াহদাহু লা শারীকা লাহু, লাহুল মুলকু ওয়া লাহুল হামদু, ওয়া হুয়া আলা কুল্লি শাইয়িন কাদীর", 100,
            )),
            "আল্লাহ ছাড়া কোনো ইলাহ নেই, তিনি একক, তাঁর কোনো শরীক নেই; রাজত্ব ও প্রশংসা তাঁরই, তিনি সব কিছুর উপর ক্ষমতাবান।",
            "There is no god but Allah alone, without partner; His is the dominion and His the praise, and He has power over all things.",
            "সহীহ বুখারী ৩২৯৩; সহীহ মুসলিম ২৬৯১", "দশটি গোলাম আযাদের সওয়াব, ১০০ নেকি, ১০০ গুনাহ মাফ এবং সেদিন সন্ধ্যা পর্যন্ত শয়তান থেকে সুরক্ষা।",
            "The reward of freeing ten slaves, a hundred good deeds written, a hundred sins erased, and protection from Shaytan that day until evening.",
        ),
        Dua(
            "istighfar_100", DuaGroups.DAILY, "আস্তাগফিরুল্লাহ ওয়া আতূবু ইলাইহি — ১০০ বার", "Astaghfirullaha wa atubu ilayh — 100 times",
            listOf(DuaStep("أَسْتَغْفِرُ اللَّهَ وَأَتُوبُ إِلَيْهِ", "আস্তাগফিরুল্লাহা ওয়া আতূবু ইলাইহি", 100)),
            "আমি আল্লাহর কাছে ক্ষমা চাই এবং তাঁর দিকে ফিরে আসি।", "I seek Allah's forgiveness and turn to Him in repentance.",
            "সহীহ মুসলিম ২৭০২; সহীহ বুখারী ৬৩০৭", "নবী ﷺ দিনে একশবার তওবা করতেন।", "The Prophet ﷺ turned to Allah in repentance a hundred times a day.",
        ),
        Dua(
            "la_hawla", DuaGroups.DAILY, "লা হাওলা ওয়ালা কুওয়্যাতা ইল্লা বিল্লাহ", "La hawla wa la quwwata illa billah",
            listOf(DuaStep("لَا حَوْلَ وَلَا قُوَّةَ إِلَّا بِاللَّهِ", "লা হাওলা ওয়ালা কুওয়্যাতা ইল্লা বিল্লাহ")),
            "আল্লাহর সাহায্য ছাড়া (গুনাহ থেকে) ফেরার কোনো উপায় নেই, (নেক কাজের) কোনো শক্তি নেই।", "There is no might and no power except with Allah.",
            "সহীহ বুখারী ৬৩৮৪; সহীহ মুসলিম ২৭০৪", "জান্নাতের ভান্ডারসমূহের একটি ভান্ডার।", "One of the treasures of Paradise.",
        ),
        Dua(
            "salawat", DuaGroups.DAILY, "দরূদ — আল্লাহুম্মা সাল্লি আলা মুহাম্মাদ", "Salawat on the Prophet ﷺ",
            listOf(DuaStep("اللَّهُمَّ صَلِّ عَلَى مُحَمَّدٍ وَعَلَى آلِ مُحَمَّدٍ", "আল্লাহুম্মা সাল্লি আলা মুহাম্মাদিওঁ ওয়া আলা আলি মুহাম্মাদ", 10)),
            "হে আল্লাহ! মুহাম্মাদ ﷺ এবং তাঁর পরিবারের উপর রহমত বর্ষণ করো।", "O Allah, send blessings upon Muhammad and the family of Muhammad.",
            "সহীহ মুসলিম ৪০৮ (সকাল-সন্ধ্যা ১০ বার: তাবারানী, সনদ নিয়ে মতভেদ আছে)", "একবার দরূদ পড়লে আল্লাহ দশটি রহমত দেন।", "Whoever sends one blessing, Allah sends ten upon him.",
        ),
        Dua(
            "rabbana_atina", DuaGroups.DAILY, "রাব্বানা আতিনা ফিদ্দুনইয়া হাসানাহ", "Rabbana atina fid-dunya hasanah",
            listOf(DuaStep("رَبَّنَا آتِنَا فِي الدُّنْيَا حَسَنَةً وَفِي الْآخِرَةِ حَسَنَةً وَقِنَا عَذَابَ النَّارِ", "রাব্বানা আতিনা ফিদ্দুনইয়া হাসানাতাওঁ ওয়া ফিল আখিরাতি হাসানাতাওঁ ওয়া কিনা আযাবান নার")),
            "হে আমাদের রব! আমাদের দুনিয়াতে কল্যাণ দাও, আখিরাতেও কল্যাণ দাও এবং জাহান্নামের আযাব থেকে রক্ষা করো।",
            "Our Lord, give us good in this world and good in the Hereafter, and protect us from the punishment of the Fire.",
            "আল-কুরআন ২:২০১; সহীহ বুখারী ৬৩৮৯", "নবী ﷺ সবচেয়ে বেশি এই দোয়া করতেন।", "The dua the Prophet ﷺ made most often.",
        ),
        Dua(
            "sleep_bismika", DuaGroups.SLEEP, "ঘুমানোর দোয়া", "Before sleeping",
            listOf(DuaStep("بِاسْمِكَ اللَّهُمَّ أَمُوتُ وَأَحْيَا", "বিসমিকা আল্লাহুম্মা আমূতু ওয়া আহইয়া")),
            "হে আল্লাহ! তোমার নামেই আমি মরি (ঘুমাই) এবং বাঁচি (জাগি)।", "In Your name, O Allah, I die and I live.",
            "সহীহ বুখারী ৬৩২৪", times = listOf("22:30"),
        ),
        Dua(
            "sleep_tasbih", DuaGroups.SLEEP, "ঘুমের আগে তাসবীহ (৩৩-৩৩-৩৪)", "Tasbih before sleep (33-33-34)",
            listOf(
                DuaStep("سُبْحَانَ اللَّهِ", "সুবহানাল্লাহ", 33),
                DuaStep("الْحَمْدُ لِلَّهِ", "আলহামদুলিল্লাহ", 33),
                DuaStep("اللَّهُ أَكْبَرُ", "আল্লাহু আকবার", 34),
            ),
            "আল্লাহ পবিত্র; সব প্রশংসা আল্লাহর; আল্লাহ সবচেয়ে বড়।", "Glory be to Allah; praise be to Allah; Allah is the Greatest.",
            "সহীহ বুখারী ৩৭০৫, ৬৩১৮; সহীহ মুসলিম ২৭২৭", "নবী ﷺ ফাতিমা (রা.)-কে বলেছেন, এটি খাদেমের চেয়ে উত্তম।", "The Prophet ﷺ told Fatimah it is better for her than a servant.",
            listOf("22:30"),
        ),
        Dua(
            "sleep_kursi", DuaGroups.SLEEP, "ঘুমের আগে আয়াতুল কুরসী", "Ayatul Kursi before sleep",
            listOf(DuaStep(KURSI, KURSI_SAY)),
            "সূরা বাকারা ২:২৫৫ (অর্থ উপরের আয়াতুল কুরসীতে)।", "Al-Baqarah 2:255.",
            "সহীহ বুখারী ২৩১১", "সকাল পর্যন্ত আল্লাহর পক্ষ থেকে একজন রক্ষক থাকে, শয়তান কাছে আসে না।", "A guardian from Allah stays with him and no devil comes near until morning.",
            listOf("22:30"),
        ),
        Dua(
            "sleep_mulk", DuaGroups.SLEEP, "ঘুমের আগে সূরা মুলক", "Surah Al-Mulk before sleep",
            listOf(DuaStep("سُورَةُ الْمُلْكِ (٦٧)", "সূরা আল-মুলক (৬৭) — ৩০ আয়াত তিলাওয়াত")),
            "৩০ আয়াতের সূরা, যা তার পাঠকারীর জন্য সুপারিশ করবে।", "A surah of thirty verses that intercedes for its reader.",
            "জামে তিরমিযী ২৮৯১; সুনানে আবু দাউদ ১৪০০", times = listOf("22:00"),
        ),
        Dua(
            "wake_up", DuaGroups.SLEEP, "ঘুম থেকে জেগে", "On waking up",
            listOf(DuaStep("الْحَمْدُ لِلَّهِ الَّذِي أَحْيَانَا بَعْدَ مَا أَمَاتَنَا وَإِلَيْهِ النُّشُورُ", "আলহামদু লিল্লাহিল্লাযী আহইয়ানা বা'দা মা আমাতানা ওয়া ইলাইহিন নুশূর")),
            "সব প্রশংসা আল্লাহর, যিনি আমাদের মৃত্যুর (ঘুমের) পর জীবিত করেছেন, আর তাঁর কাছেই ফিরে যেতে হবে।",
            "Praise be to Allah who gave us life after He had caused us to die, and to Him is the return.",
            "সহীহ বুখারী ৬৩২৪", times = listOf("05:00"),
        ),
        Dua(
            "eat_before", DuaGroups.FOOD, "খাওয়ার শুরুতে", "Before eating",
            listOf(DuaStep("بِسْمِ اللَّهِ", "বিসমিল্লাহ")),
            "আল্লাহর নামে (শুরু করছি)। শুরুতে ভুলে গেলে: বিসমিল্লাহি আউয়ালাহু ওয়া আখিরাহু (بِسْمِ اللَّهِ أَوَّلَهُ وَآخِرَهُ) — শুরু ও শেষ আল্লাহর নামে।",
            "In the name of Allah. If you forgot at the start: Bismillahi awwalahu wa akhirahu — in the name of Allah at its beginning and end.",
            "সহীহ বুখারী ৫৩৭৬; সুনানে আবু দাউদ ৩৭৬৭; জামে তিরমিযী ১৮৫৮",
        ),
        Dua(
            "eat_after", DuaGroups.FOOD, "খাওয়ার পর", "After eating",
            listOf(DuaStep("الْحَمْدُ لِلَّهِ الَّذِي أَطْعَمَنِي هَذَا وَرَزَقَنِيهِ مِنْ غَيْرِ حَوْلٍ مِنِّي وَلَا قُوَّةٍ", "আলহামদু লিল্লাহিল্লাযী আত'আমানী হাযা ওয়া রাযাকানীহি মিন গাইরি হাওলিম মিন্নী ওয়ালা কুওয়্যাহ")),
            "সব প্রশংসা আল্লাহর, যিনি আমাকে এটি খাইয়েছেন এবং আমার কোনো শক্তি-সামর্থ্য ছাড়াই আমাকে এ রিযিক দিয়েছেন।",
            "Praise be to Allah who fed me this and provided it for me without any might or power from me.",
            "সুনানে আবু দাউদ ৪০২৩; জামে তিরমিযী ৩৪৫৮", "আগের গুনাহ মাফ হয় (হাদীসের ভাষ্য অনুযায়ী)।", "Past sins are forgiven (as the hadith says).",
        ),
        Dua(
            "leave_home", DuaGroups.HOME, "ঘর থেকে বের হওয়ার দোয়া", "Leaving home",
            listOf(DuaStep("بِسْمِ اللَّهِ، تَوَكَّلْتُ عَلَى اللَّهِ، وَلَا حَوْلَ وَلَا قُوَّةَ إِلَّا بِاللَّهِ", "বিসমিল্লাহি তাওয়াক্কালতু আলাল্লাহ, ওয়ালা হাওলা ওয়ালা কুওয়্যাতা ইল্লা বিল্লাহ")),
            "আল্লাহর নামে বের হলাম, আল্লাহর উপর ভরসা করলাম; আল্লাহ ছাড়া কোনো শক্তি ও সামর্থ্য নেই।",
            "In the name of Allah; I put my trust in Allah; there is no might and no power except with Allah.",
            "সুনানে আবু দাউদ ৫০৯৫; জামে তিরমিযী ৩৪২৬", "তাকে বলা হয়: তুমি হিদায়াত পেলে, যথেষ্ট হলে, রক্ষা পেলে; শয়তান দূরে সরে যায়।",
            "It is said to him: you are guided, sufficed and protected, and the devil moves away from him.",
        ),
        Dua(
            "toilet_enter", DuaGroups.HOME, "টয়লেটে ঢোকার আগে", "Entering the toilet",
            listOf(DuaStep("بِسْمِ اللَّهِ، اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنَ الْخُبُثِ وَالْخَبَائِثِ", "বিসমিল্লাহ, আল্লাহুম্মা ইন্নী আঊযু বিকা মিনাল খুবুসি ওয়াল খাবাইস")),
            "আল্লাহর নামে। হে আল্লাহ! আমি তোমার কাছে পুরুষ ও নারী শয়তান (সব অপবিত্রতা) থেকে আশ্রয় চাই।",
            "In the name of Allah. O Allah, I seek refuge in You from the male and female devils (all impurity).",
            "সহীহ বুখারী ১৪২; সহীহ মুসলিম ৩৭৫",
        ),
        Dua(
            "toilet_leave", DuaGroups.HOME, "টয়লেট থেকে বের হয়ে", "Leaving the toilet",
            listOf(DuaStep("غُفْرَانَكَ", "গুফরানাকা")),
            "(হে আল্লাহ!) তোমার কাছে ক্ষমা চাই।", "(O Allah,) I ask Your forgiveness.",
            "সুনানে আবু দাউদ ৩০; জামে তিরমিযী ৭",
        ),
        Dua(
            "sneeze", DuaGroups.HOME, "হাঁচি দিলে ও উত্তরে", "Sneezing and the reply",
            listOf(
                DuaStep("الْحَمْدُ لِلَّهِ", "আলহামদুলিল্লাহ (যে হাঁচি দিল)"),
                DuaStep("يَرْحَمُكَ اللَّهُ", "ইয়ারহামুকাল্লাহ (যে শুনল)"),
                DuaStep("يَهْدِيكُمُ اللَّهُ وَيُصْلِحُ بَالَكُمْ", "ইয়াহদীকুমুল্লাহু ওয়া ইউসলিহু বালাকুম (হাঁচিদাতার উত্তর)"),
            ),
            "সব প্রশংসা আল্লাহর। — আল্লাহ তোমার উপর রহম করুন। — আল্লাহ তোমাদের হিদায়াত দিন এবং তোমাদের অবস্থা ভালো করুন।",
            "Praise be to Allah. — May Allah have mercy on you. — May Allah guide you and set your affairs right.",
            "সহীহ বুখারী ৬২২৪",
        ),
        Dua(
            "mosque_enter", DuaGroups.MOSQUE, "মসজিদে প্রবেশের দোয়া", "Entering the mosque",
            listOf(DuaStep("اللَّهُمَّ افْتَحْ لِي أَبْوَابَ رَحْمَتِكَ", "আল্লাহুম্মাফতাহ লী আবওয়াবা রাহমাতিক")),
            "হে আল্লাহ! আমার জন্য তোমার রহমতের দরজাগুলো খুলে দাও।", "O Allah, open for me the gates of Your mercy.",
            "সহীহ মুসলিম ৭১৩",
        ),
        Dua(
            "mosque_leave", DuaGroups.MOSQUE, "মসজিদ থেকে বের হওয়ার দোয়া", "Leaving the mosque",
            listOf(DuaStep("اللَّهُمَّ إِنِّي أَسْأَلُكَ مِنْ فَضْلِكَ", "আল্লাহুম্মা ইন্নী আসআলুকা মিন ফাদলিক")),
            "হে আল্লাহ! আমি তোমার অনুগ্রহ চাই।", "O Allah, I ask You of Your bounty.",
            "সহীহ মুসলিম ৭১৩",
        ),
        Dua(
            "travel", DuaGroups.TRAVEL, "যানবাহনে চড়ার / সফরের দোয়া", "Riding / travelling",
            listOf(DuaStep(
                "سُبْحَانَ الَّذِي سَخَّرَ لَنَا هَذَا وَمَا كُنَّا لَهُ مُقْرِنِينَ، وَإِنَّا إِلَى رَبِّنَا لَمُنْقَلِبُونَ",
                "সুবহানাল্লাযী সাখখারা লানা হাযা ওয়ামা কুন্না লাহু মুকরিনীন, ওয়া ইন্না ইলা রাব্বিনা লামুনকালিবূন",
            )),
            "পবিত্র তিনি, যিনি একে আমাদের বশীভূত করে দিয়েছেন, অথচ আমরা একে বশ করতে সক্ষম ছিলাম না; আর আমরা অবশ্যই আমাদের রবের দিকে ফিরে যাব।",
            "Glory be to Him who has subjected this to us, and we could never have done it ourselves; and to our Lord we will surely return.",
            "আল-কুরআন ৪৩:১৩-১৪; সহীহ মুসলিম ১৩৪২",
        ),
    )

    /** Every dua: the first set, then the larger collection by group. */
    val all: List<Dua> = base + MoreDuas.morning + MoreDuas.salah + MoreDuas.sleep + MoreDuas2.daily + MoreDuas3.quran + MoreDuas2.distress +
        MoreDuas2.forgiveness + MoreDuas2.illness + MoreDuas3.family + MoreDuas2.social + MoreDuas3.wudu + MoreDuas3.food + MoreDuas3.dress +
        MoreDuas3.home + MoreDuas3.mosque + MoreDuas3.travel + MoreDuas3.weather

    private val byIds by lazy { all.associateBy { it.id } }
    fun byId(id: String): Dua? = byIds[id]
}
