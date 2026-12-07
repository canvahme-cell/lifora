package com.lifora.core.model.records

/**
 * A plain-language guide to medicines common in Bangladesh: what each is for, how it works, and what to be careful
 * about. [brands] are well-known examples only (many companies make the same medicine). [rx] = only on a doctor's
 * prescription. General information for adults, not a substitute for a doctor or the package leaflet.
 */
data class GuideMed(
    val id: String,
    val group: String,
    val generic: String,
    val brands: String,
    val useBn: String,
    val useEn: String,
    val howBn: String,
    val howEn: String,
    val cautionBn: String,
    val cautionEn: String,
    val rx: Boolean = false,
) {
    /** True when a medicine name written by the user is this one (generic or brand, any case). */
    fun matches(name: String): Boolean {
        val n = norm(name)
        if (n.isBlank()) return false
        val keys = (listOf(generic.substringBefore('(')) + brands.split(',')).map { norm(it) }.filter { it.length >= 3 }
        // Whole words only: "Napa 500" is Napa, "Aceclofenac" is not Ace.
        return keys.any { k -> n == k || n.startsWith("$k ") || n.endsWith(" $k") || n.contains(" $k ") }
    }

    private fun norm(t: String) = t.lowercase().replace(Regex("[^a-z0-9\\u0980-\\u09ff]+"), " ").trim()
}

/** A short health tip. */
data class HealthTip(val group: String, val icon: String, val titleBn: String, val titleEn: String, val bn: String, val en: String)

object MedGuide {
    const val PAIN = "PAIN"
    const val STOMACH = "STOMACH"
    const val ALLERGY = "ALLERGY"
    const val ANTIBIOTIC = "ANTIBIOTIC"
    const val DIABETES = "DIABETES"
    const val HEART = "HEART"
    const val VITAMIN = "VITAMIN"
    const val OTHER = "OTHER"
    val groups = listOf(PAIN, STOMACH, ALLERGY, ANTIBIOTIC, DIABETES, HEART, VITAMIN, OTHER)

    val medicines: List<GuideMed> = listOf(
        // ---- Pain and fever
        GuideMed(
            "paracetamol", PAIN, "Paracetamol", "Napa, Ace",
            "জ্বর এবং হালকা থেকে মাঝারি ব্যথা: মাথাব্যথা, গা-হাত-পা ব্যথা, দাঁতব্যথা।", "Fever and mild to moderate pain: headache, body ache, toothache.",
            "মস্তিষ্কে ব্যথা ও জ্বরের সংকেত তৈরিকারী উপাদান (প্রোস্টাগ্ল্যান্ডিন) কমায় এবং শরীরের তাপ নিয়ন্ত্রণ কেন্দ্রে কাজ করে জ্বর নামায়।",
            "Lowers the brain's pain and fever signals (prostaglandins) and acts on the body's temperature centre.",
            "প্রাপ্তবয়স্কের দিনে ৪ গ্রামের (৫০০ মি.গ্রা.-র ৮টি) বেশি নয়, দুই ডোজের মাঝে অন্তত ৪-৬ ঘণ্টা। লিভারের রোগ বা মদ্যপানে সতর্ক। সর্দি-কাশির অনেক ঔষধেও প্যারাসিটামল থাকে—একসাথে দুবার হয়ে যাচ্ছে কিনা দেখুন। ডেঙ্গুতে জ্বরের জন্য এটিই নিরাপদ পছন্দ।",
            "Adults: no more than 4 g a day (8 × 500 mg), at least 4–6 hours apart. Care with liver disease or alcohol. Many cold remedies also contain paracetamol—don't double up. The safe choice for fever in dengue.",
        ),
        GuideMed(
            "paracetamol_caffeine", PAIN, "Paracetamol + Caffeine", "Napa Extra, Ace Plus",
            "মাথাব্যথা, মাইগ্রেনের ব্যথা।", "Headache and migraine pain.",
            "ক্যাফেইন প্যারাসিটামলের ব্যথানাশক কাজ একটু বাড়ায় ও দ্রুত করে।", "Caffeine makes paracetamol work a little better and faster.",
            "ঘুম না আসা, বুক ধড়ফড় হতে পারে—রাতে এড়িয়ে চলুন, সাথে বেশি চা-কফি নয়। প্যারাসিটামলের সব সতর্কতা প্রযোজ্য।",
            "Can cause sleeplessness and palpitations—avoid at night and don't add lots of tea or coffee. All paracetamol cautions apply.",
        ),
        GuideMed(
            "ibuprofen", PAIN, "Ibuprofen", "",
            "ব্যথা ও প্রদাহ: পেশি-জয়েন্টের ব্যথা, দাঁতব্যথা, মাসিকের ব্যথা।", "Pain with inflammation: muscle and joint pain, toothache, period pain.",
            "NSAID: প্রদাহ তৈরিকারী এনজাইম (COX) বন্ধ করে ব্যথা, ফোলা ও জ্বর কমায়।", "An NSAID: blocks the COX enzymes that make inflammation, easing pain, swelling and fever.",
            "খালি পেটে নয়। গ্যাস্ট্রিক আলসার, কিডনি রোগ, হার্টের রোগ ও গর্ভাবস্থার শেষ ৩ মাসে নয়। ডেঙ্গু সন্দেহ হলে একদম নয় (রক্তপাতের ঝুঁকি)।",
            "Not on an empty stomach. Avoid with stomach ulcers, kidney or heart disease and late pregnancy. Never if dengue is possible (bleeding risk).",
        ),
        GuideMed(
            "diclofenac", PAIN, "Diclofenac", "",
            "বাত, কোমর-জয়েন্টের ব্যথা, আঘাতের ব্যথা।", "Arthritis, back and joint pain, pain after injury.",
            "NSAID: প্রদাহের রাসায়নিক (প্রোস্টাগ্ল্যান্ডিন) কমায়।", "An NSAID: lowers inflammatory prostaglandins.",
            "পেটে ঘা/রক্তক্ষরণ, কিডনি ও হার্টের ঝুঁকি—যত কম সময় সম্ভব, খাবারের পরে। ডেঙ্গুতে নয়। জেল/মলম ত্বকে কম ঝুঁকিপূর্ণ।",
            "Stomach bleeding, kidney and heart risk—shortest time possible, after food. Not in dengue. Gels on the skin carry less risk.",
            rx = true,
        ),
        GuideMed(
            "aspirin", HEART, "Aspirin 75 mg", "Ecosprin",
            "হার্ট অ্যাটাক ও স্ট্রোক প্রতিরোধে রক্ত জমাট বাঁধা কমানো (ডাক্তারের পরামর্শে)।", "Prevents clots after or at high risk of heart attack and stroke (on a doctor's advice).",
            "রক্তের অণুচক্রিকা (প্লেটলেট) একসাথে জমাট বাঁধা কমায়।", "Stops platelets sticking together.",
            "নিজে থেকে শুরু বা বন্ধ করবেন না। রক্তপাত, কালো পায়খানা হলে ডাক্তার। ডেঙ্গুতে ও শিশুদের নয়। দাঁত তোলা/অপারেশনের আগে ডাক্তারকে জানান।",
            "Don't start or stop on your own. See a doctor for bleeding or black stools. Not in dengue or for children. Tell the dentist or surgeon.",
            rx = true,
        ),
        // ---- Stomach
        GuideMed(
            "omeprazole", STOMACH, "Omeprazole", "Seclo, Losectil",
            "গ্যাস্ট্রিক, বুকজ্বালা (অম্বল), পাকস্থলীর ঘা।", "Acidity, heartburn, stomach ulcers.",
            "পাকস্থলীর এসিড তৈরির 'পাম্প' (প্রোটন পাম্প) বন্ধ করে এসিড অনেক কমায়।", "Switches off the stomach's acid 'pump' (proton pump).",
            "খাবারের ৩০-৬০ মিনিট আগে। মাসের পর মাস নিজে থেকে খাবেন না—ক্যালসিয়াম, ম্যাগনেসিয়াম ও ভিটামিন B12 কমতে পারে। গিলতে কষ্ট, ওজন কমা, কালো পায়খানা হলে ডাক্তার।",
            "Take 30–60 minutes before food. Not for months on your own—can lower calcium, magnesium and B12. See a doctor for trouble swallowing, weight loss or black stools.",
        ),
        GuideMed(
            "esomeprazole", STOMACH, "Esomeprazole", "Sergel, Maxpro",
            "গ্যাস্ট্রিক, অম্বল, রিফ্লাক্স, আলসার।", "Acidity, heartburn, reflux, ulcers.",
            "ওমিপ্রাজলের মতোই প্রোটন পাম্প বন্ধ করে এসিড কমায়।", "Like omeprazole, blocks the proton pump.",
            "খাবারের আগে। দীর্ঘদিনের জন্য ডাক্তারের পরামর্শ নিন।", "Before food. Long-term use only on a doctor's advice.",
        ),
        GuideMed(
            "pantoprazole", STOMACH, "Pantoprazole", "Pantonix",
            "গ্যাস্ট্রিক, অম্বল, আলসার।", "Acidity, heartburn, ulcers.",
            "প্রোটন পাম্প বন্ধ করে এসিড কমায়।", "Blocks the proton pump.",
            "সকালের খাবারের আগে। দীর্ঘদিন নিজে থেকে নয়।", "Before breakfast. Not long-term on your own.",
        ),
        GuideMed(
            "antacid", STOMACH, "Antacid (Aluminium + Magnesium hydroxide)", "Entacyd Plus",
            "হঠাৎ অম্বল বা বুকজ্বালার দ্রুত উপশম।", "Quick relief of heartburn.",
            "পাকস্থলীর এসিডকে সরাসরি নিষ্ক্রিয় করে—কয়েক মিনিটে কাজ করে।", "Neutralises stomach acid directly—works in minutes.",
            "অন্য ঔষধের (বিশেষ করে অ্যান্টিবায়োটিক, আয়রন, থাইরয়েড) সাথে অন্তত ২ ঘণ্টা ব্যবধান রাখুন। কিডনি রোগে সতর্ক।",
            "Keep 2 hours away from other medicines (antibiotics, iron, thyroid). Care with kidney disease.",
        ),
        GuideMed(
            "domperidone", STOMACH, "Domperidone", "Motigut",
            "বমি বমি ভাব, পেট ভার, পেট ফাঁপা।", "Nausea, fullness, bloating.",
            "পাকস্থলী দ্রুত খালি করে এবং বমির সংকেত কমায়।", "Empties the stomach faster and calms nausea signals.",
            "খাবারের ১৫-৩০ মিনিট আগে, কয়েক দিনের বেশি নয়। হৃদরোগ বা হৃদস্পন্দনের সমস্যায় ডাক্তারের পরামর্শ ছাড়া নয়।",
            "15–30 minutes before food, for a few days only. Not with heart rhythm problems without a doctor.",
        ),
        GuideMed(
            "ondansetron", STOMACH, "Ondansetron", "Emistat",
            "বমি (গ্যাস্ট্রো, অপারেশন বা কেমোথেরাপির পর)।", "Vomiting (stomach bugs, after surgery or chemotherapy).",
            "মস্তিষ্ক ও অন্ত্রে বমির সংকেতবাহী সেরোটোনিন (5-HT3) বন্ধ করে।", "Blocks serotonin (5-HT3) signals that trigger vomiting.",
            "কোষ্ঠকাঠিন্য ও মাথাব্যথা হতে পারে। হৃদস্পন্দনের সমস্যা থাকলে ডাক্তারকে জানান।", "May cause constipation or headache. Tell the doctor about heart rhythm problems.",
            rx = true,
        ),
        GuideMed(
            "ors", STOMACH, "ORS (Oral rehydration salt)", "Orsaline-N",
            "ডায়রিয়া, বমি, গরমে ঘাম থেকে পানিশূন্যতা।", "Dehydration from diarrhoea, vomiting or heat.",
            "লবণ ও গ্লুকোজ একসাথে থাকায় অন্ত্র দ্রুত পানি ও লবণ শুষে নেয়।", "Salt and glucose together let the gut absorb water fast.",
            "এক প্যাকেট পুরো আধা লিটার (৫০০ মি.লি.) বিশুদ্ধ পানিতে—কম পানিতে নয়। ১২ ঘণ্টা পর বাকিটা ফেলে দিন। প্রতিবার পাতলা পায়খানার পর খান।",
            "One sachet in a full half litre (500 ml) of clean water—never less water. Throw away after 12 hours. Drink after every loose stool.",
        ),
        GuideMed(
            "zinc", STOMACH, "Zinc (for children's diarrhoea)", "",
            "শিশুর ডায়রিয়ায় ORS-এর সাথে ১০ দিন।", "With ORS for 10 days in a child's diarrhoea.",
            "অন্ত্রের সেরে ওঠা দ্রুত করে ও পরের কয়েক মাস ডায়রিয়ার ঝুঁকি কমায়।", "Heals the gut faster and lowers diarrhoea for months after.",
            "ডায়রিয়া থেমে গেলেও পুরো ১০ দিন। ডোজ বয়স অনুযায়ী—ডাক্তার বা প্যাকেট দেখুন।", "All 10 days even if diarrhoea stops. Dose by age—ask or read the pack.",
        ),
        GuideMed(
            "metronidazole", STOMACH, "Metronidazole", "Flagyl, Amodis",
            "আমাশয় ও কিছু জীবাণুর সংক্রমণ (প্রেসক্রিপশনে)।", "Amoebic dysentery and some infections (on prescription).",
            "জীবাণুর DNA নষ্ট করে তাদের মেরে ফেলে।", "Damages the germs' DNA.",
            "চিকিৎসার সময় ও শেষের ২ দিন মদ একদম নয়। মুখে ধাতব স্বাদ স্বাভাবিক। পুরো কোর্স শেষ করুন।",
            "No alcohol during and for 2 days after. A metallic taste is common. Finish the course.",
            rx = true,
        ),
        GuideMed(
            "hyoscine", STOMACH, "Hyoscine butylbromide", "Buscopan",
            "পেট মোচড়ানো ব্যথা, মাসিকের খিঁচুনি।", "Cramping tummy pain, period cramps.",
            "অন্ত্র ও জরায়ুর মাংসপেশি শিথিল করে খিঁচুনি কমায়।", "Relaxes the muscles of the gut and womb.",
            "গ্লুকোমা, প্রস্টেট বা প্রস্রাব আটকে যাওয়ার সমস্যায় নয়। তীব্র বা টানা ব্যথায় ডাক্তার (অ্যাপেন্ডিসাইটিস হতে পারে)।",
            "Not with glaucoma or trouble passing urine. Severe or lasting pain needs a doctor (could be appendicitis).",
        ),
        GuideMed(
            "lactulose", STOMACH, "Lactulose", "Avolac",
            "কোষ্ঠকাঠিন্য।", "Constipation.",
            "অন্ত্রে পানি টেনে এনে পায়খানা নরম করে।", "Draws water into the bowel to soften stools.",
            "কাজ করতে ১-২ দিন লাগতে পারে। পেট ফাঁপা হতে পারে। প্রচুর পানি পান করুন।", "May take 1–2 days. Can cause wind. Drink plenty of water.",
        ),
        GuideMed(
            "ispaghula", STOMACH, "Ispaghula husk (Isabgul)", "Isabgul",
            "কোষ্ঠকাঠিন্য, IBS।", "Constipation, IBS.",
            "প্রাকৃতিক আঁশ পানি শুষে পায়খানা নরম ও স্বাভাবিক করে।", "Natural fibre soaks up water and bulks the stool.",
            "এক গ্লাস পানিতে মিশিয়ে সাথে সাথে খান, শুকনো গিলবেন না। অন্য ঔষধের সাথে ২ ঘণ্টা ব্যবধান।", "Stir into a full glass of water and drink at once—never dry. 2 hours away from other medicines.",
        ),
        // ---- Allergy, cold, breathing
        GuideMed(
            "cetirizine", ALLERGY, "Cetirizine", "Alatrol",
            "অ্যালার্জি: হাঁচি, নাক দিয়ে পানি, চুলকানি, আমবাত।", "Allergy: sneezing, runny nose, itching, hives.",
            "শরীরের অ্যালার্জির রাসায়নিক হিস্টামিনের কাজ (H1) বন্ধ করে।", "Blocks histamine (H1), the body's allergy chemical.",
            "ঘুম ঘুম লাগতে পারে—খাওয়ার পর গাড়ি চালাবেন না। সাধারণত রাতে।", "Can make you drowsy—don't drive. Usually at night.",
        ),
        GuideMed(
            "fexofenadine", ALLERGY, "Fexofenadine", "Fexo",
            "অ্যালার্জিক সর্দি, চুলকানি—কম ঘুম ভাব।", "Hay fever and itching—with little drowsiness.",
            "হিস্টামিন (H1) বন্ধ করে, মস্তিষ্কে কম যায় তাই ঘুম কম।", "Blocks histamine and hardly enters the brain.",
            "কমলা, আপেল বা আঙুরের রসের সাথে খাবেন না—শোষণ কমে যায়; পানি দিয়ে খান।", "Not with orange, apple or grapefruit juice—take with water.",
        ),
        GuideMed(
            "pheniramine", ALLERGY, "Pheniramine", "Avil",
            "অ্যালার্জি, পোকার কামড়ের চুলকানি।", "Allergy, itchy insect bites.",
            "পুরনো ধরনের অ্যান্টিহিস্টামিন।", "An older antihistamine.",
            "বেশ ঘুম আনে—গাড়ি চালানো বা ভারী যন্ত্রের কাজ নয়।", "Quite sedating—no driving or machinery.",
        ),
        GuideMed(
            "montelukast", ALLERGY, "Montelukast", "Monas",
            "হাঁপানি প্রতিরোধ, অ্যালার্জিক সর্দি।", "Preventing asthma, allergic rhinitis.",
            "শ্বাসনালী সরু করে এমন রাসায়নিক (লিউকোট্রিন) বন্ধ করে।", "Blocks leukotrienes that narrow the airways.",
            "হঠাৎ টানের ঔষধ নয়—নিয়মিত রাতে। মন খারাপ, ঘুমের সমস্যা বা দুঃস্বপ্ন হলে ডাক্তারকে জানান।", "Not for a sudden attack—take regularly at night. Report mood or sleep changes.",
            rx = true,
        ),
        GuideMed(
            "salbutamol", ALLERGY, "Salbutamol", "Sultolin",
            "শ্বাসকষ্ট, হাঁপানির টান (ইনহেলার সবচেয়ে কার্যকর)।", "Wheeze and asthma attacks (inhalers work best).",
            "শ্বাসনালীর মাংসপেশি শিথিল করে দ্রুত শ্বাস সহজ করে।", "Relaxes airway muscles within minutes.",
            "বুক ধড়ফড় ও হাত কাঁপা হতে পারে। সপ্তাহে কয়েকবারের বেশি লাগলে হাঁপানি নিয়ন্ত্রণে নেই—ডাক্তার দেখান।",
            "May cause shaking and a fast heartbeat. Needing it more than a few times a week means asthma isn't controlled.",
        ),
        // ---- Antibiotics
        GuideMed(
            "amoxicillin", ANTIBIOTIC, "Amoxicillin", "Moxacil",
            "ব্যাকটেরিয়ার সংক্রমণ: গলা, কান, সাইনাস, বুক (প্রেসক্রিপশনে)।", "Bacterial infections of the throat, ear, sinus, chest (on prescription).",
            "ব্যাকটেরিয়ার কোষপ্রাচীর তৈরি বন্ধ করে তাদের মেরে ফেলে।", "Stops bacteria building their cell walls.",
            "পেনিসিলিনে অ্যালার্জি থাকলে নয়। ভালো লাগলেও পুরো কোর্স শেষ করুন। সাধারণ সর্দি-জ্বর (ভাইরাস) এ কোনো কাজ করে না।",
            "Not with penicillin allergy. Finish the course even when better. Useless for colds and flu (viruses).",
            rx = true,
        ),
        GuideMed(
            "azithromycin", ANTIBIOTIC, "Azithromycin", "Zimax",
            "শ্বাসতন্ত্র, ত্বক ও কিছু অন্যান্য সংক্রমণ (প্রেসক্রিপশনে)।", "Chest, skin and some other infections (on prescription).",
            "ব্যাকটেরিয়ার প্রোটিন তৈরি বন্ধ করে।", "Stops bacteria making proteins.",
            "সাধারণত দিনে একবার, ৩-৫ দিন। নিজে থেকে খাওয়ায় বাংলাদেশে প্রতিরোধ (resistance) অনেক বেড়েছে—শুধু প্রেসক্রিপশনে।",
            "Usually once a day for 3–5 days. Self-use has made resistance common in Bangladesh—prescription only.",
            rx = true,
        ),
        GuideMed(
            "cefixime", ANTIBIOTIC, "Cefixime", "Cef-3",
            "টাইফয়েড, প্রস্রাবের সংক্রমণ, কিছু শ্বাসতন্ত্রের সংক্রমণ (প্রেসক্রিপশনে)।", "Typhoid, urine and some chest infections (on prescription).",
            "ব্যাকটেরিয়ার কোষপ্রাচীর তৈরি বন্ধ করে।", "Blocks bacterial cell-wall building.",
            "পুরো কোর্স শেষ করুন। পাতলা পায়খানা হতে পারে—খুব বেশি হলে ডাক্তার।", "Finish the course. Can cause loose stools—see a doctor if severe.",
            rx = true,
        ),
        GuideMed(
            "ciprofloxacin", ANTIBIOTIC, "Ciprofloxacin", "Ciprocin",
            "প্রস্রাব ও অন্ত্রের কিছু সংক্রমণ (প্রেসক্রিপশনে)।", "Some urine and gut infections (on prescription).",
            "ব্যাকটেরিয়ার DNA কপি হওয়া বন্ধ করে।", "Stops bacteria copying their DNA.",
            "দুধ, দই, ক্যালসিয়াম, আয়রন বা অ্যান্টাসিডের সাথে নয় (২ ঘণ্টা আগে/৬ ঘণ্টা পরে)। গোড়ালি বা টেন্ডনে ব্যথা হলে বন্ধ করে ডাক্তার। শিশু ও গর্ভবতীদের সাধারণত নয়।",
            "Not with milk, yoghurt, calcium, iron or antacids (2 h before / 6 h after). Stop and see a doctor for tendon pain. Usually not for children or in pregnancy.",
            rx = true,
        ),
        // ---- Diabetes
        GuideMed(
            "metformin", DIABETES, "Metformin", "Comet",
            "টাইপ-২ ডায়াবেটিস।", "Type 2 diabetes.",
            "লিভারে নতুন চিনি তৈরি কমায় এবং শরীরকে ইনসুলিনে ভালো সাড়া দিতে সাহায্য করে।", "Cuts sugar made by the liver and helps the body respond to insulin.",
            "খাবারের সাথে বা পরে। শুরুতে পেটের সমস্যা হতে পারে, ধীরে কমে। কিডনি রোগ থাকলে বা CT স্ক্যানে কনট্রাস্ট দেওয়ার আগে ডাক্তারকে জানান।",
            "With or after food. Stomach upset at first usually settles. Tell the doctor about kidney disease or before a contrast scan.",
            rx = true,
        ),
        GuideMed(
            "gliclazide", DIABETES, "Gliclazide", "",
            "টাইপ-২ ডায়াবেটিস।", "Type 2 diabetes.",
            "অগ্ন্যাশয় থেকে বেশি ইনসুলিন বের করে।", "Makes the pancreas release more insulin.",
            "খাবার বাদ দিলে সুগার বেশি কমে যেতে পারে (হাইপো): ঘাম, কাঁপুনি, বুক ধড়ফড়, অস্থিরতা—সাথে সাথে চিনি/গ্লুকোজ বা মিষ্টি খান।",
            "Skipping meals can drop sugar too low (hypo): sweating, shaking, palpitations—take sugar or glucose at once.",
            rx = true,
        ),
        GuideMed(
            "insulin", DIABETES, "Insulin", "",
            "ডায়াবেটিস (টাইপ-১ ও অনেক টাইপ-২)।", "Diabetes (type 1 and many type 2).",
            "রক্ত থেকে চিনি কোষে ঢুকতে সাহায্য করে, যেভাবে শরীরের নিজের ইনসুলিন করে।", "Moves sugar from the blood into cells, like the body's own insulin.",
            "নির্দিষ্ট সময়ে খাবার খান। না খোলা ইনসুলিন ফ্রিজে রাখুন (জমাবেন না)। প্রতিবার ইনজেকশনের জায়গা বদলান। হাইপোর লক্ষণ চিনুন এবং সাথে চিনি রাখুন।",
            "Eat on time. Keep unopened pens in the fridge (never frozen). Rotate injection sites. Know hypo signs and carry sugar.",
            rx = true,
        ),
        // ---- Heart and blood pressure
        GuideMed(
            "amlodipine", HEART, "Amlodipine", "Camlodin",
            "উচ্চ রক্তচাপ, বুকে ব্যথা (অ্যানজাইনা)।", "High blood pressure, angina.",
            "রক্তনালীর দেয়াল শিথিল করে প্রসারিত করে, ফলে চাপ কমে।", "Relaxes and widens blood vessels.",
            "গোড়ালি ফোলা ও মাথাব্যথা হতে পারে। প্রেশার ঠিক থাকলেও নিজে বন্ধ করবেন না।", "May cause ankle swelling or headache. Don't stop because the pressure is normal.",
            rx = true,
        ),
        GuideMed(
            "losartan", HEART, "Losartan", "Angilock",
            "উচ্চ রক্তচাপ; ডায়াবেটিসে কিডনি সুরক্ষা।", "High blood pressure; protects the kidneys in diabetes.",
            "রক্তনালী সংকুচিত করে এমন হরমোনের (অ্যানজিওটেনসিন) কাজ বন্ধ করে।", "Blocks angiotensin, a hormone that narrows vessels.",
            "গর্ভাবস্থায় একদম নয়। মাথা ঘোরা হতে পারে—ধীরে উঠুন। মাঝে মাঝে কিডনি ও পটাশিয়াম পরীক্ষা।", "Never in pregnancy. May cause dizziness—stand up slowly. Check kidneys and potassium.",
            rx = true,
        ),
        GuideMed(
            "bisoprolol", HEART, "Bisoprolol", "",
            "উচ্চ রক্তচাপ, দ্রুত হৃদস্পন্দন, হার্ট ফেইলিউর।", "High blood pressure, fast heart rate, heart failure.",
            "বিটা-ব্লকার: হৃদস্পন্দন ধীর করে এবং হার্টের চাপ কমায়।", "A beta-blocker: slows the heart and eases its work.",
            "হঠাৎ বন্ধ করবেন না। হাঁপানিতে সতর্ক। নাড়ি খুব ধীর বা মাথা ঘোরা হলে ডাক্তার।", "Never stop suddenly. Care with asthma. See a doctor for a very slow pulse or dizziness.",
            rx = true,
        ),
        GuideMed(
            "atorvastatin", HEART, "Atorvastatin", "Atova",
            "কোলেস্টেরল কমানো; হার্ট অ্যাটাক ও স্ট্রোকের ঝুঁকি কমানো।", "Lowers cholesterol; cuts heart attack and stroke risk.",
            "লিভারে কোলেস্টেরল তৈরির এনজাইম (HMG-CoA রিডাক্টেজ) বন্ধ করে।", "Blocks the liver enzyme that makes cholesterol.",
            "অকারণ পেশি ব্যথা বা দুর্বলতা হলে ডাক্তারকে জানান। গর্ভাবস্থায় নয়। খাবারে চর্বি কমানো সাথে জরুরি।",
            "Report unexplained muscle pain. Not in pregnancy. Diet still matters.",
            rx = true,
        ),
        GuideMed(
            "clopidogrel", HEART, "Clopidogrel", "",
            "স্টেন্ট, হার্ট অ্যাটাক বা স্ট্রোকের পর রক্ত জমাট প্রতিরোধ।", "Prevents clots after a stent, heart attack or stroke.",
            "অণুচক্রিকা (প্লেটলেট) জমাট বাঁধা বন্ধ করে।", "Stops platelets clumping.",
            "নিজে থেকে বন্ধ করা বিপজ্জনক। দাঁত তোলা বা অপারেশনের আগে ডাক্তারকে জানান। অস্বাভাবিক রক্তপাত হলে দ্রুত ডাক্তার।",
            "Stopping on your own is dangerous. Tell the dentist or surgeon. Seek help for unusual bleeding.",
            rx = true,
        ),
        // ---- Vitamins and minerals
        GuideMed(
            "calcium_d", VITAMIN, "Calcium + Vitamin D", "Calbo-D",
            "হাড়ের ক্ষয় প্রতিরোধ; গর্ভাবস্থা ও স্তন্যদানে।", "Bone health; pregnancy and breastfeeding.",
            "ক্যালসিয়াম হাড়ের উপাদান জোগায়, ভিটামিন D তা শোষণে সাহায্য করে।", "Calcium builds bone; vitamin D helps absorb it.",
            "আয়রন বা থাইরয়েডের ঔষধের সাথে নয় (২-৪ ঘণ্টা ব্যবধান)। কোষ্ঠকাঠিন্য হতে পারে। কিডনিতে পাথর থাকলে ডাক্তারকে জানান।",
            "Keep 2–4 hours away from iron or thyroid tablets. May constipate. Tell the doctor about kidney stones.",
        ),
        GuideMed(
            "iron_folic", VITAMIN, "Iron + Folic acid", "",
            "রক্তস্বল্পতা; গর্ভাবস্থায়।", "Anaemia; pregnancy.",
            "রক্তের হিমোগ্লোবিন তৈরি করে; ফলিক অ্যাসিড শিশুর মেরুদণ্ডের জন্মগত ত্রুটি প্রতিরোধ করে।", "Builds haemoglobin; folic acid prevents spine defects in babies.",
            "কালো পায়খানা স্বাভাবিক। লেবু/ভিটামিন সি-র সাথে ভালো শোষণ হয়; চা, দুধ বা ক্যালসিয়ামের সাথে নয়। শিশুদের নাগালের বাইরে রাখুন।",
            "Black stools are normal. Vitamin C helps; tea, milk and calcium hinder. Keep away from children.",
        ),
        GuideMed(
            "vitamin_d3", VITAMIN, "Vitamin D3", "",
            "ভিটামিন D-র ঘাটতি (বাংলাদেশে খুব সাধারণ)।", "Vitamin D deficiency (very common in Bangladesh).",
            "হাড়, পেশি ও রোগ প্রতিরোধ ক্ষমতার জন্য প্রয়োজনীয় ভিটামিন জোগায়।", "Supplies a vitamin needed for bones, muscles and immunity.",
            "বেশি মাত্রা (সাপ্তাহিক ২০,০০০-৪০,০০০ IU) দীর্ঘদিন রক্ত পরীক্ষা ছাড়া নয়। চর্বিযুক্ত খাবারের সাথে ভালো শোষণ।",
            "High weekly doses not long-term without a blood test. Absorbed better with a meal containing fat.",
        ),
        // ---- Other
        GuideMed(
            "levothyroxine", OTHER, "Levothyroxine", "Thyrox",
            "থাইরয়েড হরমোনের ঘাটতি (হাইপোথাইরয়েডিজম)।", "Underactive thyroid.",
            "শরীরে কম থাকা থাইরয়েড হরমোন পূরণ করে।", "Replaces the missing thyroid hormone.",
            "সকালে খালি পেটে শুধু পানি দিয়ে, ৩০-৬০ মিনিট পর খাবার। ক্যালসিয়াম, আয়রন বা অ্যান্টাসিড ৪ ঘণ্টা পরে। প্রতিদিন একই সময়ে; মাঝে মাঝে TSH পরীক্ষা।",
            "Every morning on an empty stomach with water, food 30–60 minutes later. Calcium, iron or antacids 4 hours apart. Check TSH regularly.",
            rx = true,
        ),
        GuideMed(
            "albendazole", OTHER, "Albendazole", "",
            "কৃমি।", "Worms.",
            "কৃমির খাবার (গ্লুকোজ) গ্রহণ বন্ধ করে তাদের মেরে ফেলে।", "Starves worms of glucose.",
            "সাধারণত ২ বছরের বেশি বয়সে। গর্ভাবস্থার প্রথম ৩ মাসে নয়। পরিবারের সবাই একসাথে খেলে ভালো; প্রতি ৬ মাসে শিশুদের কৃমিনাশক।",
            "Usually over age 2. Not in the first 3 months of pregnancy. Treat the whole family together; children every 6 months.",
        ),
        GuideMed(
            "fluconazole", OTHER, "Fluconazole", "",
            "ছত্রাক (ফাঙ্গাস) সংক্রমণ।", "Fungal infections.",
            "ছত্রাকের কোষপ্রাচীরের উপাদান তৈরি বন্ধ করে।", "Blocks a building block of the fungus's wall.",
            "অনেক ঔষধের সাথে মিথস্ক্রিয়া—যা যা খান ডাক্তারকে জানান। গর্ভাবস্থায় ডাক্তারের পরামর্শ ছাড়া নয়।", "Interacts with many medicines—tell the doctor everything you take. Not in pregnancy without advice.",
            rx = true,
        ),
        GuideMed(
            "clotrimazole", OTHER, "Clotrimazole cream", "",
            "দাদ, ছত্রাকের চর্মরোগ, ছত্রাকের চুলকানি।", "Ringworm and other fungal skin rashes.",
            "ত্বকে ছত্রাক মেরে ফেলে।", "Kills fungus on the skin.",
            "সেরে গেলেও আরও ১-২ সপ্তাহ লাগান। স্টেরয়েড মেশানো 'মিক্সড' ক্রিম নিজে থেকে লাগাবেন না—দাদ আরও ছড়ায়।",
            "Keep using 1–2 weeks after it clears. Avoid steroid-mixed creams on your own—they spread ringworm.",
        ),
        GuideMed(
            "povidone", OTHER, "Povidone-iodine", "",
            "কাটা-ছেঁড়া, ক্ষত জীবাণুমুক্ত করা।", "Cleaning cuts and wounds.",
            "আয়োডিন জীবাণু মেরে ফেলে।", "Iodine kills germs.",
            "আগে পরিষ্কার পানিতে ধুয়ে নিন। থাইরয়েড রোগে বা বড় ক্ষতে দীর্ঘদিন নয়।", "Rinse with clean water first. Not long-term with thyroid disease or on large wounds.",
        ),
    )

    val tips: List<HealthTip> = listOf(
        HealthTip("SAFE", "💊", "অ্যান্টিবায়োটিক নিজে থেকে নয়", "No antibiotics on your own",
            "সর্দি-কাশি-জ্বরের বেশিরভাগই ভাইরাস, অ্যান্টিবায়োটিক কাজ করে না। প্রেসক্রিপশন পেলে ভালো লাগলেও পুরো কোর্স শেষ করুন; বাকি ঔষধ অন্যকে দেবেন না।",
            "Most coughs, colds and fevers are viral—antibiotics don't help. When prescribed, finish the course and never share leftovers."),
        HealthTip("SAFE", "📦", "মেয়াদ ও রাখার জায়গা", "Expiry and storage",
            "ঠান্ডা, শুকনো, আলো থেকে দূরে, শিশুদের নাগালের বাইরে রাখুন। মেয়াদোত্তীর্ণ ঔষধ খাবেন না। সিরাপ খোলার পর সাধারণত ১ মাস।",
            "Keep cool, dry, out of light and away from children. Never take expired medicine. Opened syrups usually last a month."),
        HealthTip("SAFE", "📋", "ডাক্তারকে সব ঔষধ জানান", "Tell the doctor everything you take",
            "ভিটামিন, হারবাল ও গ্যাস্ট্রিকের ঔষধসহ যা যা খান তা বলুন—অনেক ঔষধ একে অপরের কাজ বদলে দেয়। Lifora-র ডাক্তারের রিপোর্ট দেখাতে পারেন।",
            "Mention vitamins, herbal and acidity medicines too—many medicines interact. Show Lifora's doctor report."),
        HealthTip("FEVER", "🦟", "ডেঙ্গু সন্দেহ হলে", "If dengue is possible",
            "জ্বরের জন্য শুধু প্যারাসিটামল; আইবুপ্রোফেন, ডাইক্লোফেনাক বা অ্যাসপিরিন একদম নয়। প্রচুর তরল খান। পেটে তীব্র ব্যথা, বারবার বমি, রক্তপাত, অস্থিরতা বা প্রস্রাব কমে যাওয়া—সাথে সাথে হাসপাতাল। জ্বর কমার পরের ২-৩ দিন সবচেয়ে ঝুঁকিপূর্ণ।",
            "Paracetamol only for fever—never ibuprofen, diclofenac or aspirin. Drink plenty. Severe tummy pain, repeated vomiting, bleeding, restlessness or little urine—go to hospital at once. The 2–3 days after the fever drops are the riskiest."),
        HealthTip("FEVER", "🌡️", "জ্বরে কী করবেন", "Fever at home",
            "হালকা কাপড়, ভেজা কাপড়ে শরীর মোছা, প্রচুর পানি-স্যুপ-ফলের রস। ৩ দিনের বেশি জ্বর, খিঁচুনি, শ্বাসকষ্ট বা শিশুর নিস্তেজ ভাব থাকলে ডাক্তার।",
            "Light clothes, sponge with lukewarm water, plenty of fluids. See a doctor for fever over 3 days, fits, breathlessness or a drowsy child."),
        HealthTip("STOMACH", "🥤", "ঘরে ORS না থাকলে", "No ORS at home?",
            "আধা লিটার বিশুদ্ধ পানিতে এক চিমটি (আধা চা চামচের কম) লবণ ও এক মুঠ গুড় বা ৬ চা চামচ চিনি—লবণ বেশি দেবেন না। যত দ্রুত সম্ভব প্যাকেট ORS আনুন।",
            "Half a litre of clean water with a pinch of salt (under half a teaspoon) and 6 teaspoons of sugar—never too much salt. Get packet ORS as soon as you can."),
        HealthTip("STOMACH", "🍽️", "গ্যাস্ট্রিক কমাতে", "Less acidity",
            "সময়মতো অল্প অল্প খান, ঝাল-ভাজা ও রাতে দেরিতে খাওয়া কমান, খাওয়ার পর ২-৩ ঘণ্টা শোবেন না, ধূমপান ছাড়ুন।",
            "Eat small meals on time, less spicy-fried food, don't lie down for 2–3 hours after eating, stop smoking."),
        HealthTip("HEART", "❤️", "রক্তচাপ মাপুন", "Know your blood pressure",
            "৩০ বছরের পর বছরে অন্তত একবার, উচ্চ রক্তচাপ থাকলে নিয়মিত। লবণ কম, প্রতিদিন ৩০ মিনিট হাঁটা, ওজন নিয়ন্ত্রণ। Lifora-র স্বাস্থ্য প্রবণতায় মাপ লিখে রাখুন।",
            "At least yearly after 30, regularly if high. Less salt, walk 30 minutes a day, watch your weight. Log readings in Lifora's trends."),
        HealthTip("EMERGENCY", "🧠", "স্ট্রোক চিনুন (মুখ-হাত-কথা-সময়)", "Spot a stroke (FAST)",
            "মুখ বেঁকে যাওয়া, এক হাত দুর্বল, কথা জড়িয়ে যাওয়া—এর যেকোনোটি হলে এক মুহূর্ত দেরি না করে হাসপাতালে নিন (জাতীয় জরুরি সেবা ৯৯৯)।",
            "Face drooping, arm weakness, slurred speech—any one means go to hospital immediately (999 in Bangladesh)."),
        HealthTip("EMERGENCY", "💔", "হার্ট অ্যাটাকের লক্ষণ", "Heart attack signs",
            "বুকে চাপ বা ব্যথা যা হাত, চোয়াল বা পিঠে ছড়ায়, ঘাম, শ্বাসকষ্ট—দ্রুত হাসপাতাল। ডায়াবেটিস রোগী ও নারীদের লক্ষণ কম স্পষ্ট হতে পারে।",
            "Chest pressure spreading to the arm, jaw or back, sweating, breathlessness—hospital at once. Signs can be milder in diabetes and in women."),
        HealthTip("EMERGENCY", "🐍", "সাপে কাটলে", "Snake bite",
            "শান্ত রাখুন, আক্রান্ত অঙ্গ নাড়াবেন না, শক্ত বাঁধন দেবেন না, কাটবেন না বা ওঝার কাছে নয়—সরাসরি সরকারি হাসপাতালে (অ্যান্টিভেনম)।",
            "Keep calm and still, no tight tying, no cutting, no traditional healers—go straight to a government hospital for antivenom."),
        HealthTip("EMERGENCY", "🔥", "পুড়ে গেলে", "Burns",
            "২০ মিনিট ঠান্ডা (বরফ নয়) চলমান পানিতে রাখুন। টুথপেস্ট, ডিম বা তেল নয়। বড় বা মুখ-হাতের পোড়ায় হাসপাতাল।",
            "Cool under running water (not ice) for 20 minutes. No toothpaste, egg or oil. Large burns or on the face/hands need hospital."),
        HealthTip("DIABETES", "🩸", "ডায়াবেটিসে পায়ের যত্ন", "Diabetes foot care",
            "প্রতিদিন পা দেখুন, শুকনো রাখুন, খালি পায়ে হাঁটবেন না, নখ সোজা করে কাটুন। কোনো ক্ষত সারছে না মনে হলে দ্রুত ডাক্তার।",
            "Check feet daily, keep them dry, never walk barefoot, cut nails straight. A sore that won't heal needs a doctor."),
        HealthTip("DIABETES", "🍬", "সুগার হঠাৎ কমে গেলে (হাইপো)", "Low sugar (hypo)",
            "ঘাম, কাঁপুনি, বুক ধড়ফড়, ক্ষুধা, অস্থিরতা—৩-৪ চা চামচ চিনি বা গ্লুকোজ পানিতে, ১৫ মিনিট পর আবার মাপুন। অজ্ঞান হলে মুখে কিছু নয়—হাসপাতাল।",
            "Sweating, shaking, palpitations, hunger—3–4 teaspoons of sugar or glucose in water, recheck in 15 minutes. If unconscious, nothing by mouth—hospital."),
        HealthTip("CHILD", "👶", "শিশুর বিপদচিহ্ন", "Danger signs in children",
            "খেতে না পারা, বারবার বমি, খিঁচুনি, দ্রুত শ্বাস বা বুক দেবে যাওয়া, খুব নিস্তেজ—দেরি না করে ডাক্তার বা হাসপাতাল।",
            "Can't feed, vomits everything, fits, fast breathing or chest in-drawing, very drowsy—doctor or hospital now."),
        HealthTip("CHILD", "💉", "টিকা সময়মতো", "Vaccines on time",
            "EPI-এর সব টিকা বিনামূল্যে; কার্ড সাথে রাখুন। Lifora-র টিকা ট্যাবে পরের তারিখ লিখে রাখলে মনে করিয়ে দেবে।",
            "All EPI vaccines are free; keep the card. Add the next date in Lifora's Vaccines tab for a reminder."),
        HealthTip("LIFE", "💧", "পানি ও গরম", "Water and heat",
            "দিনে ৮-১০ গ্লাস পানি, গরমে আরও বেশি। দুপুরের রোদে ভারী কাজ এড়িয়ে চলুন; মাথা ঘোরা, বমি, অজ্ঞান ভাব—হিটস্ট্রোক হতে পারে, ছায়ায় নিয়ে ঠান্ডা করুন।",
            "8–10 glasses a day, more in the heat. Avoid hard work in the midday sun; dizziness, vomiting, confusion may be heatstroke—cool them in the shade."),
        HealthTip("LIFE", "🧼", "হাত ধোয়া", "Hand washing",
            "খাওয়ার আগে, টয়লেটের পরে ও শিশুকে খাওয়ানোর আগে সাবান দিয়ে ২০ সেকেন্ড—ডায়রিয়া ও অনেক সংক্রমণ কমায়।",
            "Soap for 20 seconds before eating, after the toilet and before feeding a child—prevents diarrhoea and many infections."),
        HealthTip("LIFE", "😴", "ঘুম", "Sleep",
            "প্রাপ্তবয়স্কের ৭-৮ ঘণ্টা। ঘুমের ১ ঘণ্টা আগে ফোন রাখুন, প্রতিদিন একই সময়ে শুতে যান।",
            "Adults need 7–8 hours. Put the phone away an hour before bed and keep the same bedtime."),
        HealthTip("LIFE", "🧠", "মনের যত্ন", "Mental health",
            "টানা দুই সপ্তাহের বেশি মন খারাপ, ঘুম বা খাওয়ায় পরিবর্তন, আগ্রহ চলে যাওয়া—কাছের কাউকে বলুন এবং চিকিৎসকের সাহায্য নিন; এটি লজ্জার কিছু নয়।",
            "Low mood for over two weeks, changes in sleep or appetite, loss of interest—talk to someone close and get help; there is no shame in it."),
    )

    /** Two kinds of medicine taken by the same person that need care together. */
    data class Interaction(val a: Set<String>, val b: Set<String>, val bn: String, val en: String)

    private val NSAID = setOf("ibuprofen", "diclofenac")
    private val ANTIPLATELET = setOf("aspirin", "clopidogrel")
    private val MINERALS = setOf("calcium_d", "iron_folic", "antacid")
    private val PPI = setOf("omeprazole", "esomeprazole", "pantoprazole")

    val interactions: List<Interaction> = listOf(
        Interaction(setOf("ciprofloxacin"), MINERALS,
            "সিপ্রোফ্লক্সাসিন খাওয়ার ২ ঘণ্টা আগে বা ৬ ঘণ্টা পরে ক্যালসিয়াম, আয়রন বা অ্যান্টাসিড খান—একসাথে খেলে অ্যান্টিবায়োটিক কাজ করে না।",
            "Take calcium, iron or antacids 2 hours before or 6 hours after ciprofloxacin—together the antibiotic doesn't work."),
        Interaction(setOf("levothyroxine"), MINERALS,
            "থাইরয়েডের ঔষধ আর ক্যালসিয়াম/আয়রন/অ্যান্টাসিডের মাঝে অন্তত ৪ ঘণ্টা ব্যবধান রাখুন।",
            "Keep at least 4 hours between the thyroid tablet and calcium, iron or antacids."),
        Interaction(setOf("iron_folic"), setOf("calcium_d"),
            "আয়রন আর ক্যালসিয়াম একসাথে খেলে আয়রন কম শোষণ হয়—দিনের আলাদা সময়ে খান।",
            "Calcium lowers iron absorption—take them at different times of day."),
        Interaction(NSAID, ANTIPLATELET,
            "ব্যথার ঔষধ (আইবুপ্রোফেন/ডাইক্লোফেনাক) আর রক্ত পাতলা করার ঔষধ একসাথে হলে পেটে রক্তক্ষরণের ঝুঁকি বাড়ে—ডাক্তারকে জিজ্ঞেস করুন; প্যারাসিটামল নিরাপদ বিকল্প।",
            "Painkillers like ibuprofen or diclofenac with blood thinners raise the risk of stomach bleeding—ask your doctor; paracetamol is safer."),
        Interaction(NSAID, setOf("losartan"),
            "আইবুপ্রোফেন/ডাইক্লোফেনাক লোসার্টানের প্রেশার কমানোর কাজ কমিয়ে দেয় এবং কিডনির ক্ষতি করতে পারে—বেশি দিন একসাথে নয়।",
            "Ibuprofen or diclofenac weaken losartan and can harm the kidneys—not together for long."),
        Interaction(setOf("ibuprofen"), setOf("diclofenac"),
            "দুটিই একই ধরনের (NSAID) ব্যথার ঔষধ—একসাথে খাবেন না।", "Both are NSAID painkillers—never take them together."),
        Interaction(setOf("paracetamol"), setOf("paracetamol_caffeine"),
            "দুটিতেই প্যারাসিটামল আছে—একসাথে খেলে মাত্রা বেশি হয়ে লিভারের ক্ষতি হতে পারে।", "Both contain paracetamol—together the dose can harm the liver."),
        Interaction(setOf("omeprazole"), setOf("esomeprazole", "pantoprazole"),
            "একই ধরনের দুটি গ্যাস্ট্রিকের ঔষধ চলছে—সাধারণত একটিই যথেষ্ট, ডাক্তারকে জিজ্ঞেস করুন।", "Two acid medicines of the same kind—one is usually enough; ask your doctor."),
        Interaction(setOf("esomeprazole"), setOf("pantoprazole"),
            "একই ধরনের দুটি গ্যাস্ট্রিকের ঔষধ চলছে—সাধারণত একটিই যথেষ্ট।", "Two acid medicines of the same kind—one is usually enough."),
        Interaction(setOf("cetirizine", "fexofenadine"), setOf("pheniramine"),
            "দুটি অ্যালার্জির ঔষধ একসাথে—ঘুম ভাব বাড়ে; সাধারণত একটিই যথেষ্ট।", "Two antihistamines together—more drowsiness; one is usually enough."),
        Interaction(setOf("gliclazide"), setOf("insulin"),
            "গ্লিক্লাজাইড আর ইনসুলিন একসাথে হলে সুগার হঠাৎ কমে যাওয়ার (হাইপো) ঝুঁকি বেশি—নিয়মিত সুগার মাপুন, খাবার বাদ দেবেন না।",
            "Gliclazide with insulin raises the risk of low sugar—check sugar often and never skip meals."),
        Interaction(setOf("fluconazole"), setOf("atorvastatin", "gliclazide"),
            "ফ্লুকোনাজল এই ঔষধের মাত্রা রক্তে বাড়িয়ে দেয় (পেশি ব্যথা বা সুগার কমে যাওয়া)—ডাক্তারকে জানান।",
            "Fluconazole raises the level of this medicine (muscle pain or low sugar)—tell your doctor."),
        Interaction(setOf("aspirin"), setOf("clopidogrel"),
            "দুটি রক্ত পাতলা করার ঔষধ একসাথে (স্টেন্টের পর প্রায়ই ডাক্তার দেন)—রক্তপাত, কালো পায়খানা হলে দ্রুত ডাক্তার।",
            "Two blood thinners together (often prescribed after a stent)—see a doctor quickly for bleeding or black stools."),
    )

    /** Warnings for one person's medicines (guide ids), each pair once. */
    fun interactionsFor(ids: Set<String>): List<Interaction> =
        interactions.filter { i -> ids.any { it in i.a } && ids.any { it in i.b } }

    /** Guide entries that match the medicines the family takes (by generic or brand name). */
    fun forNames(names: Collection<String>): List<GuideMed> = medicines.filter { m -> names.any { m.matches(it) } }
}
