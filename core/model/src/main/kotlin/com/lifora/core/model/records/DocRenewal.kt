package com.lifora.core.model.records

/**
 * What is usually needed to renew or replace a document in Bangladesh, and the official website. A checklist to
 * tick while preparing; rules and fees change, so the official site is the final word.
 */
object DocRenewal {
    data class Plan(val site: String, val bn: List<String>, val en: List<String>)

    private val plans = mapOf(
        "PASSPORT" to Plan(
            "https://www.epassport.gov.bd",
            listOf("আগের পাসপোর্ট (মূল ও ফটোকপি)", "জাতীয় পরিচয়পত্র (NID) / জন্ম নিবন্ধন", "অনলাইনে আবেদন পূরণ (epassport.gov.bd)", "ফি অনলাইনে বা ব্যাংকে জমা, রসিদ রাখুন", "অ্যাপয়েন্টমেন্টের দিন পাসপোর্ট অফিসে ছবি ও আঙুলের ছাপ", "প্রয়োজনে পেশার প্রমাণ / NOC (সরকারি চাকরিজীবী)"),
            listOf("Old passport (original and copy)", "NID / birth registration", "Apply online (epassport.gov.bd)", "Pay the fee online or at the bank; keep the receipt", "Photo and fingerprints at the passport office on the appointment day", "Proof of profession / NOC if needed (government staff)"),
        ),
        "LICENSE" to Plan(
            "https://bsp.brta.gov.bd",
            listOf("আগের ড্রাইভিং লাইসেন্স", "জাতীয় পরিচয়পত্র", "রেজিস্টার্ড চিকিৎসকের মেডিকেল সার্টিফিকেট", "BRTA সার্ভিস পোর্টালে (bsp.brta.gov.bd) নবায়নের আবেদন", "ফি জমা", "নির্ধারিত দিনে BRTA অফিসে বায়োমেট্রিক"),
            listOf("Old driving licence", "NID", "Medical certificate from a registered doctor", "Apply for renewal on the BRTA service portal (bsp.brta.gov.bd)", "Pay the fee", "Biometrics at the BRTA office on the given day"),
        ),
        "NID" to Plan(
            "https://services.nidw.gov.bd",
            listOf("NID নম্বর / পুরনো কার্ড", "সংশোধন হলে প্রমাণপত্র (জন্ম নিবন্ধন, সার্টিফিকেট ইত্যাদি)", "services.nidw.gov.bd-তে অ্যাকাউন্ট খুলে আবেদন", "ফি জমা (সংশোধন / হারানো কার্ড)", "স্মার্ট কার্ড সংগ্রহের খবর নিন"),
            listOf("NID number / old card", "Proof for corrections (birth registration, certificates…)", "Apply at services.nidw.gov.bd", "Pay the fee (correction / lost card)", "Check when the smart card is ready"),
        ),
        "BIRTH" to Plan(
            "https://bdris.gov.bd",
            listOf("জন্ম নিবন্ধন নম্বর", "বাবা-মায়ের জন্ম নিবন্ধন / NID", "bdris.gov.bd-তে আবেদন / সংশোধন", "ইউনিয়ন পরিষদ / পৌরসভা / সিটি কর্পোরেশনে জমা"),
            listOf("Birth registration number", "Parents' birth registration / NID", "Apply or correct at bdris.gov.bd", "Submit at the union / municipality / city office"),
        ),
        "LAND" to Plan(
            "https://ldtax.gov.bd",
            listOf("খতিয়ান / দলিলের কপি", "হোল্ডিং নম্বর", "ভূমি উন্নয়ন কর (খাজনা) অনলাইনে (ldtax.gov.bd)", "দাখিলা (রসিদ) সংরক্ষণ", "নামজারি থাকলে তার কপি"),
            listOf("Khatian / deed copy", "Holding number", "Pay land development tax online (ldtax.gov.bd)", "Keep the dakhila (receipt)", "Mutation (namjari) copy if any"),
        ),
        "INSURANCE" to Plan(
            "",
            listOf("পলিসি নম্বর", "প্রিমিয়াম জমার তারিখ ও পরিমাণ", "নমিনির তথ্য হালনাগাদ", "প্রিমিয়ামের রসিদ সংরক্ষণ"),
            listOf("Policy number", "Premium due date and amount", "Update the nominee", "Keep premium receipts"),
        ),
        "WARRANTY" to Plan(
            "",
            listOf("কেনার রসিদ / ক্যাশ মেমো", "সিরিয়াল নম্বর", "ওয়ারেন্টি কার্ড", "অনুমোদিত সার্ভিস সেন্টারের ঠিকানা ও ফোন"),
            listOf("Purchase receipt / cash memo", "Serial number", "Warranty card", "Authorised service centre address and phone"),
        ),
    )

    fun plan(docType: String): Plan? = plans[docType]
}
