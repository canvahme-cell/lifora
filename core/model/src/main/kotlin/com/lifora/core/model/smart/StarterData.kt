package com.lifora.core.model.smart

/** Built-in examples so the brain is useful from day one (Bangla, English and Banglish). The phone learns the rest. */
internal object StarterData {
    private val T = SmartKind.TASK
    private val N = SmartKind.NOTE
    private val I = SmartKind.IDEA
    private val E = SmartKind.EXPENSE
    private val R = SmartKind.INCOME
    private val L = SmartKind.LEND
    private val B = SmartKind.BORROW

    val examples: List<Pair<String, SmartKind>> = listOf(
        "কাল সকালে ব্যাংকে যেতে হবে" to T, "বিদ্যুৎ বিল দিতে হবে" to T, "আম্মুকে ফোন দিতে হবে" to T, "শুক্রবার মিটিং আছে" to T,
        "রিপোর্ট জমা দিতে হবে বৃহস্পতিবার" to T, "ডাক্তারের অ্যাপয়েন্টমেন্ট নিতে হবে" to T, "গাড়ি সার্ভিসিং করাতে হবে" to T,
        "করিম ভাইকে টাকা পাঠাতে হবে" to T, "পাসপোর্ট রিনিউ করতে হবে" to T, "বাচ্চার স্কুলের ফি জমা দিতে হবে" to T,
        "ইন্টারনেট বিল পরিশোধ করতে হবে" to T, "বাজার থেকে ডিম আনতে হবে" to T, "ওষুধ কিনতে হবে" to T, "মনে করিয়ে দিও ৫টায়" to T,
        "call the plumber tomorrow" to T, "submit tax return by 30 nov" to T, "meeting with client at 3pm" to T, "pay internet bill" to T,
        "buy milk and eggs" to T, "renew trade license" to T, "send invoice to rahim" to T, "book bus ticket for eid" to T,
        "kal office e jete hobe" to T, "bill dite hobe" to T, "ammu ke call korte hobe" to T, "remind me to water the plants" to T,
        "need to fix the laptop" to T, "follow up with supplier" to T, "pick up parcel from courier" to T, "doctor appointment friday 6pm" to T,

        "বাজার ৮৫০ টাকা" to E, "রিকশা ভাড়া ৬০ টাকা" to E, "দুপুরে বিরিয়ানি খেলাম ৩২০ টাকা" to E, "ওষুধ কিনলাম ৪৫০ টাকা" to E,
        "বিদ্যুৎ বিল দিলাম ১২০০ টাকা" to E, "মোবাইল রিচার্জ ১০০ টাকা" to E, "উবারে অফিস গেলাম ২৮০ টাকা" to E, "বাসা ভাড়া ১৫০০০ দিলাম" to E,
        "চাল ডাল তেল ২৩০০ টাকা" to E, "জামা কিনলাম ১৮০০" to E, "সিএনজি ভাড়া ২৫০" to E, "চা নাস্তা ৮০ টাকা" to E,
        "মাছ মাংস ১৯০০ টাকা খরচ" to E, "দোকানের মাল কিনলাম ১২০০০ টাকা" to E, "কর্মচারীর বেতন দিলাম ৮০০০" to E,
        "lunch 250 tk" to E, "uber 340 taka" to E, "paid electricity bill 1350" to E, "groceries 2200 tk" to E, "bought shoes 2500" to E,
        "internet bill 1000 tk paid" to E, "coffee 180 tk" to E, "bazar korlam 900 taka" to E, "rickshaw 50 tk" to E, "pathao 120 taka" to E,
        "medicine 650 tk" to E, "shop rent paid 20000" to E, "fuel 1500 tk" to E, "gift for sister 3000 tk" to E, "donation 500 taka" to E,

        "বেতন পেলাম ৪৫০০০ টাকা" to R, "দোকানে আজ বিক্রি ১৮৫০০ টাকা" to R, "করিম ভাই ৫০০০ টাকা ফেরত দিলেন" to R, "কমিশন পেলাম ২০০০" to R,
        "বাড়ি ভাড়া পেলাম ১২০০০" to R, "লাভ হলো ৩০০০ টাকা" to R, "received salary 52000" to R, "sold old phone 8000 tk" to R,
        "client paid 15000 taka" to R, "refund received 450 tk" to R, "sales today 9500 tk" to R, "beton pelam 30000" to R,

        "আইডিয়া: অনলাইনে শাড়ি বিক্রির পেজ" to I, "ব্যবসার নতুন পরিকল্পনা: হোম ডেলিভারি" to I, "হয়তো একটা ইউটিউব চ্যানেল খোলা যায়" to I,
        "idea: app for tracking rent" to I, "what if we sell on daraz" to I, "maybe start a podcast" to I, "plan to open a second shop" to I,
        "business idea cloud kitchen" to I, "ভাবছি ছাদে বাগান করবো" to I,

        "রহিমকে ৫০০০ টাকা ধার দিলাম" to L, "করিম ভাইকে ২০০০ টাকা দিলাম, পরের মাসে ফেরত দেবে" to L, "lent Sohel 3000 tk" to L,
        "gave Rahim 5000 tk, he will return on the 15th" to L, "rahim ke 1000 taka dhar dilam" to L,
        "করিমের কাছ থেকে ১০০০০ টাকা ধার নিলাম" to B, "ভাইয়ের কাছ থেকে ৫০০০ নিলাম, ফেরত দিতে হবে" to B, "borrowed 2000 tk from Jamal" to B,
        "রহিম ভাইয়ের নম্বর 01712345678" to N, "ওয়াইফাই পাসওয়ার্ড বাসার রাউটারের নিচে" to N, "বইয়ের নাম: আরোগ্য নিকেতন" to N,
        "গাড়ির নম্বর ঢাকা মেট্রো গ ১২-৩৪৫৬" to N, "মিটিংয়ে যা বলা হলো তার সারাংশ" to N, "প্রিয় গানের তালিকা" to N,
        "recipe: chicken curry with yogurt" to N, "notes from the seminar" to N, "parking at level 2 slot 14" to N,
        "favourite quote: be kind" to N, "shoe size 42" to N, "আজ মনটা ভালো ছিল" to N, "doctor said walk 30 minutes daily" to N,
    )
}
