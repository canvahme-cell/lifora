package com.lifora.core.model.finance

/**
 * A money movement read from a bKash / Nagad / Rocket / bank notification or SMS, or a recharge or pack told of by the phone
 * company; then [provider] is [AccountType.OTHER] when it does not say what it was paid with.
 */
data class MoneyMessage(
    val provider: AccountType,
    val incoming: Boolean,
    val amountMinor: Long,
    val feeMinor: Long = 0,
    val counterparty: String = "",
    val reference: String = "",
    val kind: String = "",
    /** The shop, biller or phone company that was paid, by name. */
    val payee: String = "",
)

/** Reads the usual Bangladeshi mobile-money and bank messages. Unknown text gives null (nothing is guessed). */
object MoneyMessages {
    private val BN = "০১২৩৪৫৬৭৮৯"
    private fun latin(s: String) = s.map { c -> BN.indexOf(c).takeIf { it >= 0 }?.let { '0' + it } ?: c }.joinToString("")

    private val amountRe = Regex("""(?:tk\.?|bdt|৳|taka|টাকা)\s*:?\s*([\d,]+(?:\.\d{1,2})?)|([\d,]+(?:\.\d{1,2})?)\s*(?:tk|taka|bdt|টাকা)""", RegexOption.IGNORE_CASE)
    private val feeRe = Regex("""(?:(?<![a-z])(?:fee|charge)|(?<!রি)চার্জ)\s*:?\s*(?:tk\.?|bdt|৳)?\s*([\d,]+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
    /** The number the provider gives a transaction, whole ("2026120808-2-1181810"): by it the same one is known again. */
    private val idRe = Regex("""(?:trxid|txnid|trx id|txn id|tr id|transaction id)\s*[:.]?\s*([A-Z0-9][A-Z0-9-]{4,}[A-Z0-9])""", RegexOption.IGNORE_CASE)
    // A bank's own number. With a wallet, "Ref" is what the sender typed ("RENT2026"), which comes back every month.
    private val bankRefRe = Regex("""\bref(?:erence)?(?: no)?\s*[:.]?\s*((?=[A-Z-]*\d)[A-Z0-9][A-Z0-9-]{4,}[A-Z0-9])""", RegexOption.IGNORE_CASE)
    private val OUT_KINDS = listOf("cash out", "send money", "payment", "debited")
    // Money that came in is named as such first: a message about it may also speak of "Add Money" or "Cash In".
    private val IN_KINDS = listOf("received", "cash in", "add money", "credited")
    // A standalone BD mobile number. The digit boundaries stop it matching a 10-digit run inside a long account or Tr Id.
    private val phoneRe = Regex("""(?<!\d)(?:\+?88)?0?1[3-9]\d{8}(?!\d)""")
    // A labelled amount with no currency word, e.g. CellFin's "Amount: 6000.00". Used only when no Tk-tagged amount is found.
    private val labeledAmountRe = Regex("""\bamount\s*:?\s*(?:tk\.?|bdt|৳)?\s*([\d,]+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)

    /** What stands before an amount that is a fee or a balance. "Recharge" is no charge. */
    private val besideRe = Regex("""(?:(?<![a-z])(?:balance|bal|fee|charge|vat)(?![a-z])|ব্যালেন্স|(?<!রি)চার্জ)[^0-9।!\n]{0,10}$""", RegexOption.IGNORE_CASE)

    // ---- recharges and packs ----

    const val RECHARGE = "recharge"
    const val PACK = "mobile pack"
    private const val TOP_UP = """(?:re-?charge|top-?\s?up|flexi-?\s?load|easy-?\s?load|রিচার্জ|ফ্লেক্সিলোড|টপ-?\s?আপ)"""
    private val topUpRe = Regex(TOP_UP, RegexOption.IGNORE_CASE)
    private val packRe = Regex("""(?<![a-z])(?:\d+\s*(?:gb|mb|min|mins|minutes?)|pack(?:age)?|bundle|data|internet|minutes?)(?![a-z])|জিবি|এমবি|মিনিট|প্যাক|বান্ডেল""", RegexOption.IGNORE_CASE)
    /** "Your recharge of Tk 50 has been received" is money spent; "You have received Tk 500. Recharge now!" is not. */
    private val topUpCame = Regex("""$TOP_UP(?:[^.!।]|\.\d){0,80}(?:received|credited|গ্রহণ)|received\s(?:[^.!।]|\.\d){0,20}$TOP_UP""", RegexOption.IGNORE_CASE)
    private val doneRe = Regex("""(?<![a-z])(?:successful(?:ly)?|success|completed|approved|has been (?:re-?charged|purchased|activated|received|credited)|recharged|purchased|activated)(?![a-z])|সফল|সম্পন্ন|কিনেছেন|চালু হয়েছে""", RegexOption.IGNORE_CASE)
    private val failedRe = Regex("""(?<![a-z])(?:failed|unsuccessful|declined|cancell?ed|not successful|could not be)(?![a-z])|ব্যর্থ|সফল হয়নি|বাতিল""", RegexOption.IGNORE_CASE)
    /** An advert speaks of money nobody has moved. */
    private val offerRe = Regex("""(?<![a-z])(?:get|enjoy|offer|up to|upto|win|on (?:successful |every |any )?(?:payment|recharge|purchase)|dial|till|until)(?![a-z])|অফার|পান |পাবেন|ডায়াল|জিতুন|উপভোগ""", RegexOption.IGNORE_CASE)
    private val conditionRe = Regex("""(?<![a-z])(?:on|after|upon|with|if|when) (?:a |your |every |any )?success|সফল (?:রিচার্জ|পেমেন্ট)(?:ে|ের|\s+করলে)""", RegexOption.IGNORE_CASE)
    private val movedRe = Regex("""(?<![a-z])(?:received|debited|credited|withdrawn|deposited|you (?:have )?(?:sent|paid)|paid|spent|sent|refunded)(?![a-z])|পেয়েছেন|পাঠিয়েছেন|জমা""", RegexOption.IGNORE_CASE)
    /** Bought with what was on the SIM: that money was counted when it was recharged. */
    private val simBalanceRe = Regex("""(?:from|using|with|by) (?:your |the )?(?:main |account |mobile |sim )?balance|main balance|মূল ব্যালেন্স|ব্যালেন্স থেকে""", RegexOption.IGNORE_CASE)

    private val OPERATOR_NAMES = listOf(
        "Grameenphone" to Regex("""grameen\s?phone|গ্রামীণফোন|(?<![a-z])(?:my)?gp(?![a-z])""", RegexOption.IGNORE_CASE),
        "Banglalink" to Regex("""bangla\s?link|বাংলালিংক|(?<![a-z])mybl(?![a-z])""", RegexOption.IGNORE_CASE),
        "Robi" to Regex("""robi axiata|(?<![a-z])(?:my ?)?robi(?![a-z])|রবি(?![\u0980-\u09FF])""", RegexOption.IGNORE_CASE),
        "Airtel" to Regex("""(?<![a-z])airtel|এয়ারটেল""", RegexOption.IGNORE_CASE),
        "Teletalk" to Regex("""teletalk|টেলিটক""", RegexOption.IGNORE_CASE),
        "Skitto" to Regex("""skitto|স্কিটো""", RegexOption.IGNORE_CASE),
    )

    /** The phone company named in [s], if any. */
    fun operator(s: String): String? = OPERATOR_NAMES.firstOrNull { it.second.containsMatchIn(s) }?.first

    /** The company whose own app or SMS this is. */
    private fun operatorOf(source: String): String? = MoneyApps.OPERATORS[source] ?: source.takeIf { '.' !in it && it.length <= 14 }?.let(::operator)

    /** The wallets' own SMS numbers, where the sender shows as a number. */
    private val SHORT_CODES = mapOf("16247" to AccountType.BKASH, "16167" to AccountType.NAGAD, "16216" to AccountType.ROCKET)

    private fun wallets(low: String) = listOfNotNull(
        AccountType.BKASH.takeIf { "bkash" in low || "বিকাশ" in low }, AccountType.NAGAD.takeIf { "nagad" in low || "নগদ" in low }, AccountType.ROCKET.takeIf { "rocket" in low || "রকেট" in low },
    )

    private val CARD = Regex("""(?<![a-z])(?:card|visa|mastercard|amex)(?![a-z])|কার্ড""")
    private val cardSpentRe = Regex("""(?<![a-z])(?:spent|purchase[d]?|charged|used|pos transaction|e-?com(?:merce)?)(?![a-z])""")
    private val payeeRes = listOf(
        Regex("""(?:merchant|biller|paid to|operator)(?: name)?\s*[:.-]\s*([^\n,;|]{2,40}?)(?=\s+(?:amount|tk|bdt|৳|fee|msisdn|trx|txn|ref|date|time|number|balance)\b|[\n,;|.]|$)""", RegexOption.IGNORE_CASE),
        Regex("""payment (?:of )?(?:tk\.?|bdt|৳)\s*[\d,.]+\s+to\s+(.{2,48}?)\s+(?:is |was |has been )?success""", RegexOption.IGNORE_CASE),
        Regex("""(?<![a-z])(?:spent|purchase|used|charged|transaction)(?![a-z]).{0,60}?\sat\s+([^\n,;|.]{2,40}?)(?=\s+(?:is|on|was|has)\b|[\n,;|.]|$)""", RegexOption.IGNORE_CASE),
    )

    private fun payee(t: String): String = payeeRes.firstNotNullOfOrNull { it.find(t)?.groupValues?.get(1)?.trim()?.takeIf { s -> s.any(Char::isLetter) } }.orEmpty().take(40)

    private fun minor(s: String): Long {
        val clean = s.replace(",", "")
        val parts = clean.split('.')
        return (parts[0].toLongOrNull() ?: 0) * 100 + (parts.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toLongOrNull() ?: 0)
    }

    fun provider(source: String, text: String): AccountType? {
        val s = (source + " " + text).lowercase()
        // The company's own app or SMS: what it was paid with, when it says so. Several named are a list to choose from.
        if (operatorOf(source) != null) return wallets(s).let { w ->
            when {
                w.size == 1 -> w.single()
                w.isEmpty() && CARD.containsMatchIn(s) -> AccountType.BANK
                else -> AccountType.OTHER
            }
        }
        val bankStatement = Regex("""a/c|acct|account|card""").containsMatchIn(s) &&
            ("debited" in s || "credited" in s || "withdrawn" in s || "deposited" in s)
        return when {
            // A bank-account statement wins even when it names a wallet as the other side
            // ("BDT 500 debited from your A/C ... and credited to bKash wallet ..."): the money moved in the bank account.
            bankStatement -> AccountType.BANK
            SHORT_CODES[source.takeLast(5)] != null -> SHORT_CODES[source.takeLast(5)]
            CARD.containsMatchIn(s) && cardSpentRe.containsMatchIn(s) && MoneyApps.PACKAGES[source].let { it == null || it == AccountType.BANK } && wallets(source.lowercase()).isEmpty() -> AccountType.BANK
            "bkash" in s || "বিকাশ" in s -> AccountType.BKASH
            "nagad" in s || "নগদ" in s -> AccountType.NAGAD
            "rocket" in s || ("dbbl" in s && "mobile" in s) -> AccountType.ROCKET
            // Copied SMS often lack the brand (it is only the sender): bKash writes "TrxID", Nagad "TxnID".
            Regex("""\btrx\s?id\b""").containsMatchIn(s) && ("tk" in s || "৳" in s) -> AccountType.BKASH
            Regex("""\btxn\s?id\b""").containsMatchIn(s) && ("tk" in s || "৳" in s) && !Regex("""a/c|acct|card""").containsMatchIn(s) -> AccountType.NAGAD
            // Bank app receipts (CellFin NPSB, PI Banking fund transfer) that name no mobile-money brand.
            "npsb" in s || "cellfin" in s || "fund transfer" in s || "pi banking" in s -> AccountType.BANK
            // A screen or notification too terse to tell from its text: fall back to the app's package.
            else -> MoneyApps.PACKAGES[source] ?: AccountType.OTHER.takeIf { (topUpRe.containsMatchIn(s) || packRe.containsMatchIn(s)) && operator(s) != null }
        }
    }

    /** [source] is the app package or SMS sender; [text] the notification title + text. */
    fun parse(source: String, text: String): MoneyMessage? {
        val t = latin(text)
        val p = provider(source, t) ?: return null
        val low = t.lowercase()
        val company = operatorOf(source) ?: if (p == AccountType.OTHER) operator(t) else null
        val done = doneRe.containsMatchIn(t) && !conditionRe.containsMatchIn(t)
        if (failedRe.containsMatchIn(t) && "refund" !in low && !Regex("""(?<![a-z])successful|সফল হয়েছে""").containsMatchIn(low.replace("not successful", ""))) return null
        if (offerRe.containsMatchIn(t) && !done && !movedRe.containsMatchIn(t) && idRe.find(t) == null) return null
        val topUp = topUpRe.containsMatchIn(t)
        if (company != null) {
            // Phone companies write a lot about money. Only what is over counts, and not what the SIM's own balance paid.
            if (!done || !(topUp || packRe.containsMatchIn(t) || "payment" in low || "পেমেন্ট" in low)) return null
            if (!topUp && simBalanceRe.containsMatchIn(t) && p == AccountType.OTHER) return null
        }
        // A bank P2P SMS often names both sides ("debited from your a/c ... and credited to <recipient>"): the side tied
        // to "your" account decides the direction, so check it before the generic word lists below.
        val yourDebit = ("debited" in low || "withdrawn" in low) && ("from your" in low || "from a/c" in low)
        val yourCredit = ("credited" in low || "deposited" in low) && ("to your" in low || "to a/c" in low)
        val incoming = when {
            yourDebit -> false
            yourCredit -> true
            "refund" in low || "cashback" in low && "received" in low -> true
            company != null || topUpCame.containsMatchIn(t) -> false
            listOf("received", "credited", "deposited", "cash in", "add money", "refund", "জমা", "পেয়েছেন", "গ্রহণ").any { it in low } -> true
            listOf("send money", "sent", "cash out", "payment", "paid", "debited", "withdrawn", "recharge", "purchase", "spent", "charged", "transfer to", "npsb transfer", "fund transfer", "পাঠিয়েছেন", "ক্যাশ আউট", "পেমেন্ট").any { it in low } || topUp || cardSpentRe.containsMatchIn(low) && CARD.containsMatchIn(low) -> false
            else -> return null
        }
        if ("otp" in low || "verification code" in low || "pin" in low && "amount" !in low && "tk" !in low) return null
        val fee = feeRe.find(t)?.groupValues?.get(1)?.let(::minor) ?: 0
        // The first amount that is not the fee or the balance.
        val amounts = amountRe.findAll(t).filterNot { m ->
            besideRe.containsMatchIn(t.substring(maxOf(0, m.range.first - 30), m.range.first))
        }.mapNotNull { m -> (m.groupValues[1].ifEmpty { m.groupValues[2] }).takeIf { it.isNotEmpty() }?.let(::minor) }.filter { it > 0 }.toList()
        val amount = amounts.firstOrNull()
            ?: labeledAmountRe.find(t)?.groupValues?.get(1)?.let(::minor)?.takeIf { it > 0 }
            ?: return null
        // Many amounts are a list of what was bought before, not one purchase.
        if (company != null && amounts.distinct().size > 2) return null
        val to = if (incoming) "" else payee(t).ifBlank { company.orEmpty() }.let { n -> operator(n) ?: n }.ifBlank { if (topUp) operator(t).orEmpty() else "" }
        val kind = when {
            incoming -> IN_KINDS.firstOrNull { it in low }.orEmpty()
            p != AccountType.BANK && ("send money" in low || "cash out" in low) -> OUT_KINDS.first { it in low }
            topUp && (company != null || !low.contains("payment")) -> RECHARGE
            packRe.containsMatchIn(t) && (company != null || operator(to) != null) -> PACK
            else -> OUT_KINDS.firstOrNull { it in low }.orEmpty().ifBlank { if ("paid" in low || "পেমেন্ট" in low || to.isNotBlank()) "payment" else "" }
        }
        val id = idRe.find(t) ?: if (p == AccountType.BANK) bankRefRe.find(t) else null
        return MoneyMessage(p, incoming, amount, fee, phoneRe.find(t)?.value.orEmpty(), id?.groupValues?.get(1).orEmpty(), kind, to)
    }
}
