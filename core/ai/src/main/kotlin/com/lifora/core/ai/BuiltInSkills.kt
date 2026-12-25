package com.lifora.core.ai

/** The skills that come with Lifora, in the user's language, so that they can read and change them. */
internal object BuiltInSkills {
    data class Text(val name: String, val whenTo: String, val how: String)
    data class Skill(val key: String, val en: Text, val bn: Text)

    val all = listOf(
        Skill(
            "day",
            Text("Day summary", "They ask how the day went, what happened, or for a summary of a day.", "1. Look up that day with day_report.\n2. Start with one honest sentence about the day.\n3. Show tasks done and left, money spent and received, prayers and habits as figures.\n4. List what is still open, the overdue ones first.\n5. End with one small, useful suggestion."),
            Text("দিনের সারাংশ", "দিনটা কেমন গেল, কী কী হলো, বা কোনো দিনের সারাংশ জানতে চাইলে।", "১. day_report দিয়ে ওই দিনটা দেখো।\n২. শুরুতে দিনটা নিয়ে একটা সত্যি কথা এক বাক্যে বলো।\n৩. শেষ হওয়া ও বাকি কাজ, খরচ ও আয়, নামাজ আর অভ্যাস সংখ্যায় দেখাও।\n৪. যা বাকি তার তালিকা দাও, সময় পেরোনোগুলো আগে।\n৫. শেষে একটা ছোট কাজের পরামর্শ দাও।"),
        ),
        Skill(
            "month",
            Text("Where the money went", "They want to understand their spending or a month's money.", "1. Look up finance_overview for this month and for last month.\n2. Say in one sentence whether they spent more or less than last month, and by how much.\n3. Show income, expense and what is left as figures.\n4. Name the three largest categories with their amounts.\n5. Point out one thing that stands out, and one realistic way to save. Do not lecture."),
            Text("মাসের খরচ বিশ্লেষণ", "মাসের খরচ বা টাকা কোথায় গেল বুঝতে চাইলে।", "১. finance_overview দিয়ে এই মাস আর গত মাস দেখো।\n২. গত মাসের চেয়ে কম না বেশি, কত, এক বাক্যে বলো।\n৩. আয়, খরচ আর হাতে থাকা টাকা সংখ্যায় দেখাও।\n৪. সবচেয়ে বড় তিনটা খাত টাকাসহ বলো।\n৫. চোখে পড়ার মতো একটা বিষয় আর টাকা বাঁচানোর একটা বাস্তব উপায় বলো। উপদেশ দিয়ো না।"),
        ),
        Skill(
            "due",
            Text("Ask for money back", "They want to write to someone who owes them money.", "1. Look up list_dues (RECEIVABLE) and find the person. If several fit, ask which one.\n2. Write a short, polite message with the amount, what it was for and since when.\n3. Warm if it is not late, clear but respectful if it is.\n4. Give the message by itself so that it can be copied, and ask whether to set a reminder."),
            Text("পাওনা টাকার তাগাদা", "যার কাছে টাকা পাওনা, তাকে লিখতে চাইলে।", "১. list_dues (RECEIVABLE) দিয়ে মানুষটাকে খুঁজে বের করো। কয়েকজন মিললে কার কথা জিজ্ঞেস করো।\n২. কত টাকা, কী বাবদ, কবে থেকে, এগুলো দিয়ে ছোট ভদ্র একটা মেসেজ লেখো।\n৩. সময় না পেরোলে নরম করে, পেরোলে স্পষ্ট কিন্তু সম্মান রেখে লেখো।\n৪. মেসেজটা আলাদা করে দাও যাতে কপি করা যায়, আর মনে করিয়ে দিতে হবে কি না জিজ্ঞেস করো।"),
        ),
        Skill(
            "bazar",
            Text("Tidy the shopping list", "They want the shopping list arranged, or to plan a trip to the bazar.", "1. Look up list_bazar.\n2. Group the things: fish and meat, vegetables, groceries, medicine, household, other.\n3. Give the rough total if prices are known, and say which have none.\n4. Name urgent things first.\n5. New things they mention go on the list as one SHOPPING card."),
            Text("বাজারের লিস্ট গোছানো", "বাজারের লিস্ট গুছিয়ে চাইলে বা বাজারে যাওয়ার আগে।", "১. list_bazar দেখো।\n২. ভাগ করে সাজাও: মাছ-মাংস, সবজি, মুদি, ওষুধ, ঘরের জিনিস, অন্যান্য।\n৩. দাম জানা থাকলে মোট আনুমানিক কত, আর কোনগুলোর দাম নেই বলো।\n৪. জরুরিগুলো আগে বলো।\n৫. নতুন কিছু বললে একটা SHOPPING কার্ডে যোগ করো।"),
        ),
        Skill(
            "week",
            Text("Plan the week", "They want to plan the coming days or feel they have too much to do.", "1. Look up list_tasks (overdue and upcoming) and list_bills.\n2. Spread the work over the days: what has a date stays, the rest goes where there is room, at most three big things a day.\n3. Show the plan day by day, short.\n4. Offer the moves as changes, so that one tap puts them in place."),
            Text("সপ্তাহের পরিকল্পনা", "সামনের দিনগুলো সাজাতে চাইলে বা কাজের চাপ বেশি মনে হলে।", "১. list_tasks (overdue আর upcoming) আর list_bills দেখো।\n২. কাজগুলো দিনে দিনে ভাগ করো: যেটার তারিখ আছে সেটা থাকবে, বাকিগুলো ফাঁকা দিনে, দিনে বড় কাজ তিনটার বেশি নয়।\n৩. দিন ধরে ধরে ছোট করে পরিকল্পনাটা দেখাও।\n৪. তারিখ বদলগুলো change হিসেবে দাও, যাতে এক চাপে হয়ে যায়।"),
        ),
        Skill(
            "note",
            Text("Tidy note from loose talk", "They talk at length about something and want it written down properly.", "1. Find what it is about and give it a clear title.\n2. Put the content under two to four short headings, with points.\n3. Keep every fact, name and number; drop repetition and filler.\n4. Things to do become separate TASK cards, the rest is one NOTE card."),
            Text("এলোমেলো কথা থেকে নোট", "কোনো বিষয়ে অনেক কথা বলে সেটা গুছিয়ে রাখতে চাইলে।", "১. কথাটা কী নিয়ে বোঝো, পরিষ্কার একটা শিরোনাম দাও।\n২. দুই থেকে চারটা ছোট উপশিরোনামে পয়েন্ট করে সাজাও।\n৩. সব তথ্য, নাম আর সংখ্যা রাখো; বারবার বলা আর বাড়তি কথা বাদ দাও।\n৪. করার মতো কাজগুলো আলাদা TASK কার্ড, বাকিটা একটা NOTE কার্ড।"),
        ),
    )
}
